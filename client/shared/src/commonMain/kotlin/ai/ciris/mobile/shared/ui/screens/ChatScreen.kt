package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.mayStart
import androidx.compose.foundation.layout.heightIn
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import ai.ciris.mobile.shared.models.chat.ChatRevisionReason
import ai.ciris.mobile.shared.models.chat.PairRoster
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.chat.RosterLine
import ai.ciris.mobile.shared.models.chat.rosterLineFor
import ai.ciris.mobile.shared.models.chat.subtitleKey
import ai.ciris.mobile.shared.models.chat.pairRoster
import ai.ciris.mobile.shared.ui.components.AttestationHistoryDialog
import ai.ciris.mobile.shared.ui.components.reasonSentence
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.answeredWords
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.Presentation
import ai.ciris.mobile.shared.models.chat.chatEntryText
import ai.ciris.mobile.shared.models.chat.canReveal
import ai.ciris.mobile.shared.models.chat.heldWords
import ai.ciris.mobile.shared.models.chat.isHeld
import ai.ciris.mobile.shared.models.chat.personBehind
import ai.ciris.mobile.shared.models.chat.viewerDuties
import ai.ciris.mobile.shared.models.chat.unopenedText
import ai.ciris.mobile.shared.models.chat.presentationOf
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.AttKind
import ai.ciris.mobile.shared.ui.components.AttOp
import ai.ciris.mobile.shared.ui.components.AttStatus
import ai.ciris.mobile.shared.ui.components.Attestation
import ai.ciris.mobile.shared.ui.components.AttestationCard
import ai.ciris.mobile.shared.ui.components.ExtraOp
import ai.ciris.mobile.shared.models.drive.isFileContentType
import ai.ciris.mobile.shared.ui.screens.files.FileCustodyHost
import ai.ciris.mobile.shared.viewmodels.CustodyTarget
import ai.ciris.mobile.shared.viewmodels.FileCustodyViewModel
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.ViewerAuthority
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.shell.composerImePadding
import ai.ciris.mobile.shared.ui.shell.imeOpen
import androidx.compose.foundation.layout.consumeWindowInsets
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The server's own ceiling (`src/contacts_chat.rs::MAX_MESSAGE_BYTES`).
 *
 * The server measures `req.body.len()` on a Rust `String` — that is UTF-8
 * BYTES. Kotlin's `String.length` is UTF-16 code UNITS, and the two disagree on
 * every character outside ASCII: an emoji is 4 bytes but 2 code units, most CJK
 * is 3 bytes and 1 unit. Gating on `length` therefore lets ~6,000 emoji (24 KB)
 * past the button to be refused at the wire, and would block a 16,000-character
 * ASCII message that the server would have accepted. Always compare
 * [utf8Size], never `length`.
 */
private const val MAX_MESSAGE_BYTES = 16 * 1024

/** The draft's size in the units the server counts: UTF-8 bytes. */
private fun String.utf8Size(): Int = encodeToByteArray().size

/**
 * **User-to-user chat** — a two-member community whose messages ARE CEG
 * attestations.
 *
 * Every message renders through the SAME [AttestationCard] +
 * `AttestationHamburger` every other CEG object on this client uses, with
 * [AttKind.Message]. That is not a stylistic choice: a chat row is a `scores`
 * attestation with an `attestation_id`, an attester, a cohort scope and a folded
 * status, and a bespoke bubble that hid those would be a second, weaker object
 * model for rows that are ordinary attestations. The card says what the row is;
 * the hamburger offers the same op vocabulary, gated the same way.
 *
 * [CegChatMessage.mine] drives BOTH the alignment (the reader's own messages sit
 * right) and the viewer authority handed to the op gate.
 *
 * Test tags:
 *  - ``chat_transcript``        — the LazyColumn
 *  - ``chat_loading``           — a read the person asked for is in flight: opening the chat, Refresh, Try again
 *  - ``chat_empty``             — the read answered, and the conversation has no messages
 *  - ``chat_msg_<attestationId>`` — one message row
 *  - ``txt_chat_reply_to.<attestationId>`` — what that message answers (0.6)
 *  - ``txt_chat_inline_file.<attestationId>`` — the file that message carries inside itself (0.6)
 *  - ``input_chat_body``        — the composer
 *  - ``btn_chat_send``          — send
 *  - ``btn_chat_refresh``       — re-read the transcript
 *  - ``chat_refusal``           — the typed refusal banner
 *  - ``chat_pair_waiting``      — a pair room still joining (0.5.218): who it waits on, no composer
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: UserChatViewModel,
    /**
     * The contact's fed-ID — the other member of a PAIR room. Null for a room
     * of more than two, which is entered by [communityId] alone (CSD-091):
     * `POST /v1/chat` is pair-only and an N-member room has no "other member".
     */
    contactKeyId: String?,
    /**
     * For a pair, the DERIVED community id from the contact card — used to tell
     * one room from another, NOT as the address to send to; the ViewModel
     * resolves the authoritative community from the node before anything can
     * be sent. For a room, the id the node listed, which IS the address.
     */
    communityId: String,
    /** Display name: the other member (alias if the peer store has one), or the room's name. */
    contactLabel: String,
    /** The room row's `member_count`, for a room; the transcript carries no roster. */
    memberCount: Int? = null,
    /** The contact was removed and the chat stays ([UserChatViewModel.contactEnded]): from here on it is a room. */
    contactEnded: Boolean = false,
    /**
     * Asks whether to start a chat with this person, where the look found none ([ai.ciris.mobile.shared.api.mayStart]):
     * the one start sheet (CSD-110), whose confirm alone invites. Null leaves the button out.
     */
    chats: ai.ciris.mobile.shared.viewmodels.ChatsViewModel? = null,
    /** Their invitation whose accept was just confirmed ([UserChatViewModel.enter]). */
    accept: String? = null,
    /** The one "Where is this file" card (CSD-107), offered on a row that is a file. */
    custody: FileCustodyViewModel? = null,
    /** This room's files panel (CSD-091, CSD-110): a view model for one room's drive. Null hides the panel. */
    roomFiles: ((roomId: String) -> ai.ciris.mobile.shared.viewmodels.FilesViewModel)? = null,
    /** Open the Moderation forms for an item's author in this room (CSD-065). Null leaves the items out. */
    onModerateItem: ((communityId: String, authorKeyId: String) -> Unit)? = null,
    /**
     * Start or join this room's call (CSD-134), with the room's id as the node
     * resolved it: a pair opened from a contact has only a derived id until then,
     * and on 0.6 none at all. Null on a node that does not declare calls.
     */
    onCall: ((communityId: String) -> Unit)? = null,
    /**
     * Leave this room (CSD-091 `leave`): offered on every room the app lists, a two-person chat included,
     * because a person can always leave a room (the owner's ruling, CIRISServer#1071). Called once the
     * node answered the leave, to go back to the list. Null hides Leave (the chat beside a call).
     */
    onLeft: (() -> Unit)? = null,
    /** What is flagged in this chat (CSD-153), a moderator's list. Null draws no way to it. */
    flagged: ai.ciris.mobile.shared.viewmodels.FlaggedItemsViewModel? = null,
) {
    chats?.let { StartChatSheet(it, onChat = { _, _ -> viewModel.lookAgain() }, onNot = viewModel::lookAgain) { _, _ -> viewModel.lookAgain() } }
    val community by viewModel.community.collectAsState()
    val servedDuties by viewModel.viewerDuties.collectAsState()
    var filesOpen by remember { mutableStateOf(false) }
    // The Files panel, opened to pick a file for this message.
    var attaching by remember { mutableStateOf(false) }
    var openingAttachment by remember { mutableStateOf<String?>(null) }
    var revealing by remember { mutableStateOf<ai.ciris.mobile.shared.models.chat.RoomModeration?>(null) }
    val attached by viewModel.attached.collectAsState()
    val acceptsAttachments by viewModel.acceptsAttachments.collectAsState()
    val roomMembers by viewModel.memberCount.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val timeline by viewModel.timeline.collectAsState()
    val transcriptLoaded by viewModel.transcriptLoaded.collectAsState()
    val loading by viewModel.loading.collectAsState()
    // Why Refresh and Send wait for a read: "again" only where this visit has read the room before.
    val readBefore by viewModel.readBefore.collectAsState()
    val loadingWhy = localizedString(if (readBefore) "mobile.chat_refresh_reason_loading" else "mobile.state_loading")
    val draft by viewModel.draft.collectAsState()
    val sending by viewModel.sending.collectAsState()
    val inviteNotSent by viewModel.inviteNotSent.collectAsState()
    val requestState by viewModel.request.collectAsState()
    val readFailed by viewModel.readFailed.collectAsState()
    val refusalReasonId by viewModel.refusalReasonId.collectAsState()
    val leaveRefused by viewModel.leaveRefused.collectAsState()
    val refusalDetail by viewModel.refusalDetail.collectAsState()
    val unsent by viewModel.unsent.collectAsState()
    val roomGone by viewModel.roomGone.collectAsState()
    val pairPhase by viewModel.pairPhase.collectAsState()
    val rosterRead by viewModel.roster.collectAsState()
    // On 0.6 the room's own row says who holds a duty in it, and which key there is this person's.
    val viewerDuties = servedDuties ?: rosterRead.viewerDuties()
    val myRoomKey = (rosterRead as? RoomRosterRead.Known)?.room?.myKeyId
    val leaving by viewModel.leaving.collectAsState()
    val left by viewModel.left.collectAsState()
    LaunchedEffect(left) { if (left != null) onLeft?.invoke() }
    val isRoom = contactKeyId == null || contactEnded
    // Who is who, from the room's own row (CSD-110 section 2.3): a pair's other person is the contact, a room's
    // members are named where this device knows the person, and a key with no name is "Member {key}".
    // The name the room's own read gives the other person (0.6.7) wins over the label the
    // screen was opened with, which is a short key when the chat was opened before a name arrived.
    val liveName = (rosterRead as? RoomRosterRead.Known)?.let { r -> r.room.chatWith?.let { r.aliases[it] } }?.takeIf { it.isNotBlank() }
    val pairName = if (isRoom) null else liveName ?: contactLabel.takeIf { it.isNotBlank() }
    // A room's title follows its own row once read: this person's label for it, else its name (CIRISClient#380).
    // A room its contact's chat was opened as keeps the title it was opened with (the founding name is nobody's).
    val liveRoomName = (rosterRead as? RoomRosterRead.Known)?.room?.takeIf { isRoom }?.let { r -> r.label?.takeIf { it.isNotBlank() }
            // A room that has become a contact's chat while it is open (who invited was proven) is called by them.
            ?: liveName?.takeIf { r.isPair }
            ?: r.name.takeIf { !r.isPair && contactLabel.isBlank() } }
    val roomRename by viewModel.roomRename.collectAsState()
    // The other person inside a sentence ("You and {who}"): their name, else "someone you haven't named yet",
    // never a key fragment (CIRISClient#406). The title keeps the standing-alone form.
    val pairWho = pairName?.takeIf { it != ai.ciris.mobile.shared.ceg.unnamedPersonTitle() } ?: ai.ciris.mobile.shared.ceg.unnamedPerson()
    val roomNames = remember(rosterRead, pairName, isRoom) {
        RoomNames(rosterRead, (rosterRead as? RoomRosterRead.Known)?.aliases ?: emptyMap(), pairName, !isRoom)
    }
    // Where the request to the other person stands, in the words their row says it in (CIRISClient#646).
    // Whom this device refuses (CSD-152): what they wrote in a room both are still in stands behind a line, and each
    // message can be opened. Kept by message, so a later read of the room closes none that was opened.
    val blocking = ai.ciris.mobile.shared.ui.components.blockingOffered()
    var openedAnyway by remember(communityId, contactKeyId) { mutableStateOf(setOf<String>()) }
    // Who is behind each key of this room, as far as any answer of this visit said it. The device learns it after somebody
    // joins (a minute, or longer), and a later answer without it, or a read that failed, takes nothing away.
    val peopleHere = remember(communityId, contactKeyId) { mutableMapOf<String, String>() }
    (rosterRead as? RoomRosterRead.Known)?.room?.members?.forEach { m -> m.person?.takeIf { it.isNotBlank() }?.let { peopleHere[m.keyId] = it } }
    messages.forEach { m -> m.authorPerson?.takeIf { it.isNotBlank() }?.let { peopleHere[m.speakerKeyId] = it } }
    val blocked = ai.ciris.mobile.shared.ui.components.blockedPeople((peopleHere.values + listOfNotNull(contactKeyId)).toSet())
    val behindBlock: (String, String?, Boolean) -> Boolean = { key, person, mine ->
        !mine && blocked.isNotEmpty() && (person?.takeIf { it.isNotBlank() } ?: peopleHere[key])?.let { it in blocked } == true
    }
    // Somebody is blocked, and a member here isn't known yet: it could be them, and nothing they write would be hidden.
    val somebodyUnknown = isRoom && blocked.isNotEmpty() &&
        (rosterRead as? RoomRosterRead.Known)?.room?.members?.any { !it.isMe && it.keyId !in peopleHere } == true
    val asked = ai.ciris.mobile.shared.ui.components.requestWords(requestState, pairWho.takeIf { it != ai.ciris.mobile.shared.ceg.unnamedPerson() })
    // A pair room still joining (ciris-server 0.5.218): not an empty room.
    val following by viewModel.following.collectAsState()
    val looked by viewModel.looked.collectAsState()
    val waitedLong by viewModel.waitedLong.collectAsState()
    val requestActFailed by viewModel.requestActFailed.collectAsState()
    val joining = !isRoom && (pairPhase != PairPhase.OPEN || following || looked != null)
    // Every phase but OPEN clears when the OTHER side's row replicates: the screen looks again on its own, the top bar's
    // refresh looks now, and after a while the wait says that it takes long and offers Look again. None of them sends.
    LaunchedEffect(joining, communityId) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (joining) {
            pace.pause(PAIR_RECHECK_MS)
            viewModel.recheck()?.join()
        }
    }

    // Whether this page has entered a chat already: one whose contact ends while it is on screen goes on as it is, and
    // one that is opened after that begins as any chat does.
    var entered by remember(viewModel) { mutableStateOf(false) }
    LaunchedEffect(communityId, contactKeyId, contactEnded) {
        val onScreen = entered
        entered = true
        if (contactKeyId == null) viewModel.enterRoom(communityId, contactLabel, memberCount)
        else if (contactEnded) viewModel.contactEnded(communityId, contactKeyId, contactLabel, memberCount, onScreen = onScreen)
        else viewModel.enter(communityId, contactKeyId, accept)
    }
    // The open room re-reads itself while it is on screen (CSD-091). The view model
    // decides whether a tick reads anything; a failed quiet read draws nothing.
    LaunchedEffect(communityId, contactKeyId) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(CHAT_POLL_MS)
            viewModel.poll()?.join()
        }
    }

    // The transcript is OLDEST FIRST, so the newest row is the last one — that
    // is what a reader entering a conversation wants under their thumb.
    val listState = rememberTestableLazyListState(name = "chat_list")
    // The keyboard coming up shrinks the transcript from below; bring the
    // newest message back above the composer when it does (CIRISClient#186).
    val keyboardUp = imeOpen()
    LaunchedEffect(keyboardUp) {
        if (timeline.isNotEmpty()) listState.scrollToItem(timeline.lastIndex)
    }
    // Only a row that is new at the BOTTOM moves the list. A late one that belongs further up (a message from an older
    // room of the same chat) is put in its place, and the rows that come back with a Refresh are not new: the person
    // goes on reading where they are.
    val shown = remember(communityId, contactKeyId) { mutableSetOf<String>() }
    LaunchedEffect(timeline) {
        val newAtTheEnd = timeline.lastOrNull()?.let { it.key !in shown } == true
        timeline.forEach { shown += it.key }
        if (newAtTheEnd) listState.scrollToItem(timeline.lastIndex)
    }

    var detailsFor by remember { mutableStateOf<String?>(null) }
    val reviseNote by viewModel.reviseNote.collectAsState()
    // 0.6 (edition 2) takes no withdraw reason, and a flag only where it holds something ([UserChatViewModel.flagsHold]).
    val onEdition2 = viewModel.onEdition2
    val history by viewModel.history.collectAsState()
    val editing by viewModel.editing.collectAsState()
    // A flag awaiting its confirm: (message, class).
    var flagging by remember { mutableStateOf<Pair<CegChatMessage, String>?>(null) }
    // An appeal awaiting its confirm: (message, grounds), and a ruling: (message, outcome).
    var appealing by remember { mutableStateOf<Pair<CegChatMessage, String>?>(null) }
    var ruling by remember { mutableStateOf<Pair<CegChatMessage, String>?>(null) }
    val moderationLabels = ModerationLabels(
        moderate = localizedString("mobile.chat_moderate_author"),
        flagReported = flagAsLabel(FLAG_REPORTED),
        flagInfohazard = flagAsLabel(FLAG_INFOHAZARD),
        clearFlag = localizedString("mobile.moderation_clear_flag"),
        appeal = APPEAL_GROUNDS.map { localizedString("mobile.moderation_appeal_$it") },
        rule = APPEAL_OUTCOMES.map { localizedString("mobile.moderation_rule_$it") },
        report = localizedString("mobile.chat_report_message"),
        onlyModerator = localizedString("mobile.files_act_only_moderator"),
        reportUnavailable = localizedString("mobile.files_act_report_unavailable"),
        notOnThisNode = localizedString("mobile.chat_moderation_not_on_this_node"),
    )
    val whereLabel = localizedString("mobile.files_custody_where")
    val blockMenuLabel = localizedString("mobile.block_menu")
    val unblockLabel = localizedString("mobile.block_menu_unblock")
    // Composable lookups, made here: the menu builder is a plain function.
    val withdrawAsLabels = ChatRevisionReason.WITHDRAW.associateWith {
        localizedString("mobile.chat_withdraw_as", "reason", localizedString("mobile.chat_reason_$it"))
    }
    val recantAsLabels = ChatRevisionReason.RECANT.associateWith {
        localizedString("mobile.chat_recant_as", "reason", localizedString("mobile.chat_reason_$it"))
    }

    roomRename?.let { r ->
        ai.ciris.mobile.shared.ui.primitives.RenameSheet(
            state = r,
            onDraft = viewModel::editRoomRename,
            onSave = viewModel::saveRoomRename,
            onCancel = viewModel::cancelRoomRename,
            tagPrefix = "chat_rename",
        )
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = {
                    Column {
                        Text((pairName ?: liveRoomName ?: contactLabel).ifBlank { localizedString("mobile.chat_title_fallback") })
                        val rosterCount = community?.memberKeyIds?.distinct()?.size ?: 0
                        // Who is in it is the room's own row's to say (CSD-110 section 2.3). Until that is read, a pair where
                        // two or more others have written is not called one-to-one. Only a 0.5 node, whose row this app
                        // does not read, is taken at its chat answer's count.
                        val pair = if (isRoom) null else pairRoster(community?.memberKeyIds ?: emptyList(), messages, onEdition2)
                        // A pair room still joining says the true step, never "Not started yet".
                        val phaseKey = pairPhase.subtitleKey()
                        val whoLine = pairWho
                        val rosterLine = when {
                            // The invitation did not reach them, so nobody is waited for: what is known, as their row says it.
                            joining && inviteNotSent != null -> asked?.takeIf { it.canRetry }?.line ?: localizedString("mobile.request_not_sent")
                            // The node keeps the request and there is no room yet. Once they said no, nobody is waited for either.
                            joining && following && asked != null -> asked.line
                            joining && phaseKey != null -> localizedString(phaseKey, "who", whoLine)
                            viewModel.readsRoomRow && (rosterRead is RoomRosterRead.Known || pair !is PairRoster.Widened) -> when (val l = rosterLineFor(rosterRead, !isRoom, pairWho.takeIf { !isRoom }, memberCount ?: roomMembers)) {
                                is RosterLine.Pair -> localizedString("mobile.chat_roster_pair", "who", l.who)
                                is RosterLine.Room -> when {
                                    l.names.isEmpty() -> localizedString("mobile.chat_roster_room_none_named", "count", l.count.toString())
                                    l.unnamed == 0 -> localizedString("mobile.chat_roster_room", mapOf("count" to l.count.toString(), "names" to l.names.joinToString(", ")))
                                    else -> localizedString(
                                        "mobile.chat_roster_room_unnamed",
                                        mapOf("count" to l.count.toString(), "names" to l.names.joinToString(", "), "unnamed" to l.unnamed.toString()),
                                    )
                                }
                                RosterLine.Unknown -> localizedString("mobile.chat_roster_unknown")
                            }
                            pair is PairRoster.Widened -> localizedString(
                                "mobile.chat_subtitle_widened",
                                mapOf(
                                    "count" to pair.people.toString(),
                                    "names" to pair.others.joinToString(", ") { ai.ciris.mobile.shared.ceg.personName(it) },
                                ),
                            )
                            pair is PairRoster.Unknown -> localizedString("mobile.chat_subtitle_roster_unknown")
                            else -> (if (pair is PairRoster.Count) pair.people else rosterCount.takeIf { it > 0 } ?: roomMembers ?: 2).let { n ->
                                if (n == 1) localizedString("mobile.chat_subtitle_members_one")
                                else localizedString("mobile.chat_subtitle_members", "count", n.toString())
                            }
                        }
                        Text(
                            rosterLine,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_chat_roster", rosterLine),
                        )
                        // Refresh is disabled while the room is being read; say why, only then.
                        if (loading) {
                            Text(
                                loadingWhy,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("txt_chat_refresh_reason", loadingWhy),
                            )
                        }
                    }
                },
                actions = {
                    val callRoom = community?.communityId.orEmpty()
                    if (onCall != null && community != null && chatCallOffered(isRoom, rosterRead)) {
                        TextButton(
                            onClick = { onCall(callRoom) },
                            modifier = Modifier.testableClickable("btn_chat_call") { onCall(callRoom) },
                        ) { Text(localizedString("mobile.chat_call")) }
                    }
                    // What this person calls the room: only where the room's own row carries `label` (#380).
                    if (isRoom && (rosterRead as? RoomRosterRead.Known)?.room?.let { ai.ciris.mobile.shared.viewmodels.roomTakesLabel(it) } == true) {
                        TextButton(
                            onClick = { viewModel.startRoomRename() },
                            modifier = Modifier.testableClickable("btn_chat_rename") { viewModel.startRoomRename() },
                        ) { Text(localizedString("mobile.own_id_rename")) }
                    }
                    // Leave: one step, on every room (CSD-091). Not once the node said the person is out of it.
                    if (chatLeaveOffered(onLeft != null, community != null, roomGone)) {
                        TextButton(
                            onClick = { viewModel.leaveRoom() },
                            enabled = !leaving,
                            modifier = Modifier.testableWithHandler("btn_chat_leave", enabled = !leaving) {
                                if (!leaving) viewModel.leaveRoom()
                            },
                        ) { Text(localizedString("mobile.community_leave")) }
                    }
                    if (roomFiles != null && community != null) {
                        TextButton(
                            onClick = { filesOpen = true },
                            modifier = Modifier.testableClickable("btn_chat_files") { filesOpen = true },
                        ) { Text(localizedString("mobile.chat_room_files")) }
                    }
                    ChatMoreMenu(
                        // The one other person of a two-person chat. In a group a person is blocked from their own message.
                        blockPerson = if (isRoom || blocking == null) null else contactKeyId,
                        onBlock = { key -> blocking?.ask(key, pairName?.takeIf { pairWho == it }) },
                        onFlagged = flagged?.takeIf {
                            viewModel.flagsHold && community != null && roomNames.showsDuties && isModerator(viewerDuties, messages)
                        }?.let { f -> { community?.let { f.open(it.communityId) }; Unit } },
                    )
                    IconButton(
                        onClick = { viewModel.refresh() },
                        enabled = !loading,
                        // Same rule as the send button: testableClickable appends
                        // an UNCONDITIONAL clickable, so a disabled refresh still
                        // fired — and a second loadMessages on the same epoch can
                        // finish first, letting the OLDER response overwrite the
                        // newer transcript. The handler re-checks what enabled
                        // gates.
                        modifier = Modifier.testableWithHandler("btn_chat_refresh", enabled = !loading) {
                            if (!loading) viewModel.refresh()
                        },
                    ) {
                        Icon(
                            CIRISIcons.refresh,
                            contentDescription = localizedString("common_refresh"),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                // The composer sits above the soft keyboard (CIRISClient#186):
                // this screen's content pads by it, not the app. The Scaffold's
                // own bottom inset is consumed first so the two do not stack.
                .consumeWindowInsets(paddingValues)
                .composerImePadding(),
        ) {
            // ── 0.6: the room exists but the other person was not invited ─────
            inviteNotSent?.let { id ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testable("state_chat_invite_not_sent", "refused"),
                ) {
                    RequestNotice(
                        line = asked?.takeIf { it.canRetry }?.line ?: localizedString("mobile.request_not_sent"),
                        reason = reasonSentence(id),
                        onRetry = viewModel::requestAgain,
                    )
                }
            }

            // ── What a withdraw or recant did, said after it (one step, no question first) ──
            reviseNote?.let { key ->
                val said = localizedString(key)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        said,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).testable("txt_chat_revise_note", said),
                    )
                    TextButton(
                        onClick = viewModel::dismissReviseNote,
                        modifier = Modifier.testableClickable("btn_chat_revise_note_dismiss") { viewModel.dismissReviseNote() },
                    ) { Text(localizedString("mobile.chat_revise_note_dismiss")) }
                }
            }

            // ── The typed refusal ─────────────────────────────────────────────
            // A pair that never opened: the refusal, or the silence, is about the request, so that is what is said.
            val requestFailed = asked?.takeIf { it.canRetry && community == null && refusalReasonId != null }
            if (refusalReasonId != null || refusalDetail != null) {
                val said = refusalWords(refusalReasonId, refusalDetail)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testable("chat_refusal", said.joinToString(" ")),
                ) {
                    if (requestFailed != null) RequestNotice(requestFailed.line, requestFailed.reason, onRetry = viewModel::requestAgain)
                    else Column(modifier = Modifier.padding(10.dp)) {
                        said.firstOrNull()?.let { line ->
                            Text(
                                line,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        said.getOrNull(1)?.let { detail ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                detail,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                            )
                        }
                        // The read itself failed. Not once the node said the person is out of the room: that is final.
                        if ((readFailed || community == null) && roomGone == null) TryAgain(viewModel::readAgain)
                    }
                }
            }

            // ── Transcript ────────────────────────────────────────────────────
            val roomState = chatRoomState(
                loading = loading,
                gone = roomGone != null,
                // The line above is about the room itself (its read, or the request to open it), not about an act: on a message, or Leave.
                failed = readFailed || (refusalReasonId != null && !leaveRefused && (community == null || joining)),
                reasonId = refusalReasonId,
                joining = joining,
                inviteRefused = inviteNotSent != null,
                read = transcriptLoaded,
                // The rows follow the messages by a moment: a room that has some is never called empty.
                empty = timeline.isEmpty() && messages.isEmpty(),
            )
            if (somebodyUnknown && roomState == "populated") {
                val said = localizedString("mobile.block_members_unknown")
                Text(
                    said, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testable("txt_chat_members_unknown", said),
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth().testable("state_chat_room", roomState)) {
                when (roomState) {
                    // A pair room waiting on someone: a state, not an empty chat
                    // and not a refusal.
                    "waiting" -> Box(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PairWaitingBlock(
                            pairPhase, pairWho, looked = looked, waitedLong = waitedLong, onLookAgain = viewModel::lookAgain,
                            onStart = chats?.takeIf { contactKeyId != null && looked?.state?.mayStart == true }?.let { c ->
                                { c.askToStart(ai.ciris.mobile.shared.models.federation.Contact(keyId = contactKeyId!!, aliasOverride = pairName?.takeIf { pairWho == it })) }
                            },
                            // The node keeps the request and has no room yet: the line the person's row says, not a phase.
                            instead = if (!following) null
                            else listOfNotNull(
                                asked?.line ?: localizedString("mobile.request_sending"), asked?.reason,
                                // A Cancel or a Try now of theirs that did not go through, as their row says it.
                                ai.ciris.mobile.shared.ui.components.requestActFailedWords(requestActFailed, onList = false),
                            ).joinToString("\n"),
                            onRetry = (viewModel::requestAgain).takeIf { following && asked?.canRetry == true },
                            onCancel = (viewModel::cancelRequest).takeIf { following && asked?.canCancel == true },
                        )
                    }

                    // Being read: the rows of the last answer are not drawn as this one's (CSD/5 L3).
                    "loading" -> Box(
                        modifier = Modifier.fillMaxSize().testable("chat_loading"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            // The first open is the request itself, and can take a while: say so, not only that something loads.
                            asked?.takeIf { requestState?.stage == ai.ciris.mobile.shared.viewmodels.RequestStage.SENDING }?.let {
                                Text(it.line, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                            }
                        }
                    }

                    // Only an answered read. A refused one is NOT an empty room: its line
                    // stands above and nothing is drawn here, or error and empty would
                    // look alike (CSD-091).
                    "empty" -> Box(
                        modifier = Modifier.fillMaxSize().testable("chat_empty"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            localizedString(if (isRoom) "mobile.chat_empty_room" else "mobile.chat_empty"),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(32.dp),
                        )
                    }

                    // Selectable across messages (CIRISClient#586): drag over several and copy, or select
                    // all. Select-all then copy gives the whole conversation, not only the rows on screen
                    // (ChatTranscriptCopy.kt): the list composes the visible rows only.
                    "populated" -> {
                        val localization = ai.ciris.mobile.shared.localization.LocalLocalization.current
                        val copyKeys = remember { TranscriptCopyKeys() }
                        val copyAll: () -> Unit = {
                            val tr: (String, Map<String, String>) -> String = { k, p -> localization?.getString(k, p) ?: k }
                            val text = transcriptCopyText(
                                transcriptCopyLines(timeline.filterNot { hiddenRow(it, behindBlock, openedAnyway) }, roomNames, tr) { row ->
                                    // driveEntryTitle's rule, outside composition.
                                    row.entry.filename?.takeIf { it.isNotBlank() }
                                        ?: tr(if (row.entry.nameUnread) "mobile.files_name_unread" else "mobile.files_untitled", emptyMap())
                                },
                            )
                            ai.ciris.mobile.shared.platform.copyToClipboard(text)
                        }
                        androidx.compose.foundation.text.selection.SelectionContainer(
                            modifier = Modifier.fillMaxSize()
                                .onPreviewKeyEvent { e ->
                                    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    val letter = when (e.key) {
                                        androidx.compose.ui.input.key.Key.A -> 'a'
                                        androidx.compose.ui.input.key.Key.C -> 'c'
                                        androidx.compose.ui.input.key.Key.CtrlLeft, androidx.compose.ui.input.key.Key.CtrlRight,
                                        androidx.compose.ui.input.key.Key.MetaLeft, androidx.compose.ui.input.key.Key.MetaRight -> null
                                        else -> '?'
                                    }
                                    when (copyKeys.keyDown(e.isCtrlPressed || e.isMetaPressed, letter)) {
                                        TranscriptCopyKeys.Act.COPY_ALL -> { copyAll(); true }
                                        TranscriptCopyKeys.Act.NONE -> false
                                    }
                                }
                                .pointerInput(copyKeys) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                            if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Press) copyKeys.pointerPressed()
                                        }
                                    }
                                },
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize().testable("chat_transcript"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(timeline, key = { it.key }) { row ->
                                    if (rowBehindBlock(row, behindBlock)) {
                                        ai.ciris.mobile.shared.ui.components.BlockedLine(
                                            file = row is ai.ciris.mobile.shared.viewmodels.RoomRow.FileAdded,
                                            tag = ChatBlockedTags.line(row.key), showTag = ChatBlockedTags.show(row.key),
                                            open = row.key in openedAnyway,
                                        ) {
                                            openedAnyway = if (row.key in openedAnyway) openedAnyway - row.key else openedAnyway + row.key
                                        }
                                        if (row.key !in openedAnyway) return@items
                                    }
                                    if (row is ai.ciris.mobile.shared.viewmodels.RoomRow.FileAdded) {
                                        FileAddedRow(
                                            row = row,
                                            names = roomNames,
                                            // Only a room with a panel can open a file. A withheld
                                            // file goes through Reveal first, as a message does;
                                            // opening it directly is refused by the node.
                                            onOpen = if (roomFiles == null || !fileOpens(row.entry)) null else ({
                                                val m = row.entry.moderation
                                                if (m != null && m.withheld && !m.revealed) revealing = m
                                                else { openingAttachment = it; filesOpen = true }
                                            }),
                                        )
                                        return@items
                                    }
                                    val msg = (row as ai.ciris.mobile.shared.viewmodels.RoomRow.Message).message
                                    // TWO AXES, ONE BRANCH (CIRISClient#37). The decision
                                    // lives in presentationOf so it can be enumerated and
                                    // tested without composing anything; this is only its
                                    // rendering. A system note is placed IN the transcript,
                                    // in order — it is part of the conversation's story,
                                    // and a toast would lose when it happened.
                                    if (msg.isSystemEntry) {
                                        SystemNoteRow(msg)
                                        return@items
                                    }
                                    // A call's opening row has no words: it is a line in the
                                    // story, saying who started a call and when.
                                    if (msg.isCallRow) {
                                        CallNoteRow(msg, roomNames)
                                        return@items
                                    }
                                    if (msg.isWordless) return@items
                                    MessageRow(
                                        message = msg,
                                        answers = remember(msg, messages, blocked, openedAnyway) {
                                            msg.answeredWords(messages.filterNot { behindBlock(it.speakerKeyId, it.authorPerson, it.mine) && it.attestationId !in openedAnyway })
                                        },
                                        names = roomNames,
                                        hideHistory = onEdition2,
                                        detailsOpen = detailsFor == msg.attestationId,
                                        // Only a room with a panel can open what a message carries.
                                        onOpenAttachment = if (roomFiles == null) null else ({ openingAttachment = it; filesOpen = true }),
                                        onReveal = { revealing = it },
                                        onHide = if (!viewModel.flagsHold) null else ({ m -> viewModel.hideAgain(m.itemAttestationId) }),
                                        extraOps = chatFileOps(msg, custody, whereLabel) + chatBlockOps(
                                            message = msg,
                                            person = rosterRead.personBehind(msg.speakerKeyId, msg.authorPerson),
                                            label = { p -> if (p in blocked) unblockLabel else blockMenuLabel },
                                            onBlock = if (blocking == null || !isRoom) null else ({ p ->
                                                blocking.ask(p, roomNames.resolve(msg.speakerKeyId, msg.authorPerson, served = msg.authorName).name)
                                            }),
                                        ) + chatReasonOps(
                                            message = msg,
                                            edition2 = onEdition2,
                                            withdrawAs = withdrawAsLabels,
                                            recantAs = recantAsLabels,
                                            onRevise = { op, r -> viewModel.revise(msg, op, r) },
                                        ) + chatModerationOps(
                                            message = msg,
                                            isModerator = isModerator(viewerDuties, messages),
                                            onModerate = onModerateItem,
                                            labels = moderationLabels,
                                            edition2 = onEdition2,
                                            // A two-person chat has no one to moderate (CIRISClient#406).
                                            held = viewModel.flagsHold && roomNames.showsDuties,
                                            myKey = myRoomKey,
                                            onFlag = { m, c -> flagging = m to c },
                                            isReviewer = holdsDuty("review", viewerDuties, messages),
                                            onAppeal = { m, g -> appealing = m to g },
                                            onRule = { m, o -> ruling = m to o },
                                            // The flag may sit on an earlier version of an edited message: the node's view names it.
                                            onClearFlag = { m -> viewModel.clearFlag(m.moderation?.itemAttestationId ?: m.attestationId) },
                                        ),
                                        onOp = { op ->
                                            // Replace / Withdraw / Recant are enabled
                                            // only where the node's `viewer_ops` lists
                                            // them (the author, a live row).
                                            when (op) {
                                                AttOp.ViewDetails -> detailsFor =
                                                    if (detailsFor == msg.attestationId) null else msg.attestationId
                                                AttOp.History -> viewModel.openHistory(msg)
                                                AttOp.Supersede -> viewModel.startEdit(msg)
                                                // One step each (the owner, 2026-12-02): the signer keeps their
                                                // own copy, which is the way back. What it did is said after.
                                                AttOp.Withdraw -> viewModel.revise(msg, "withdraw")
                                                AttOp.Recant -> viewModel.revise(msg, "recant")
                                                else -> Unit
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Composer ──────────────────────────────────────────────────────
            // Recomputed once per keystroke rather than once per recomposition:
            // encoding a 16 KB string on every frame of a scroll would be waste.
            val draftBytes = remember(draft) { draft.utf8Size() }
            // The node answered for this room and it is open: only then is there somewhere to send to. Else why not, in words.
            val openRoom = community != null && !joining && roomGone == null && transcriptLoaded && !readFailed && !loading
            val notOpenWhy = if (loading) loadingWhy
                else reasonSentence(roomGone ?: refusalReasonId.takeIf { readFailed }) ?: localizedString("mobile.chat_send_reason_room_not_open")
            // No composer while a pair room is joining: there is nobody seated
            // to carry a message to, and a field that types into nothing says
            // otherwise.
            if (!joining) Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    // Replacing: Send writes a supersede of this message, not a new one.
                    editing?.let { e ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().testable("chat_editing_banner"),
                        ) {
                            Text(
                                localizedString("mobile.chat_editing", mapOf("id" to e.attestationId.take(8))),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = viewModel::cancelEdit,
                                modifier = Modifier.testableClickable("btn_chat_edit_cancel") { viewModel.cancelEdit() },
                            ) { Text(localizedString("mobile.confirm_cancel")) }
                        }
                    }
                    // What this message carries. The node takes the file by its id
                    // in this room, so the panel it came from is this room's drive.
                    attached?.let { file ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().testable("chat_attached", file.attestationId),
                        ) {
                            Text(
                                localizedString("mobile.chat_attached", "name", file.name ?: localizedString("mobile.files_untitled")),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = viewModel::clearAttachment,
                                modifier = Modifier.testableClickable("btn_chat_attachment_remove") { viewModel.clearAttachment() },
                            ) { Text(localizedString("mobile.chat_attachment_remove")) }
                        }
                    }
                    // What the node did not take, held at the end of the conversation (CIRISClient#371).
                    // Bounded and scrolled: every unsent row is one more row of composer, and
                    // enough of them pushed the field and Send off a phone (check_scroll_reach.py).
                    if (unsent.isNotEmpty()) {
                        Column(Modifier.fillMaxWidth().heightIn(max = 160.dp).testableVerticalScroll(name = "chat_unsent")) {
                            unsent.forEach { u ->
                                // No "Try again" once the node said this person is out of the room: the answer is final.
                                UnsentRow(
                                    u, canRetry = !u.final && roomGone == null, onRetry = { viewModel.retryUnsent(u.id) }, onRemove = { viewModel.removeUnsent(u.id) },
                                    open = openRoom, notOpenWhy = notOpenWhy,
                                )
                            }
                        }
                    }
                    rememberTextInputDriver("input_chat_body", draft, enabled = !sending, onValueChange = viewModel::setDraft)
                    // ONE predicate for the button, the robot and the reason line below the row.
                    val canSend = !sending && openRoom && (draft.isNotBlank() || attached != null) &&
                        draftBytes <= MAX_MESSAGE_BYTES
                    Row(verticalAlignment = Alignment.Bottom) {
                        // Gated on the transcript: an older node drops the file. A
                        // replacement keeps the attachment it already has.
                        if (openRoom && acceptsAttachments && roomFiles != null && editing == null) {
                            TextButton(
                                onClick = { attaching = true; filesOpen = true },
                                enabled = !sending,
                                modifier = Modifier.testableWithHandler("btn_chat_attach", enabled = !sending) {
                                    if (!sending) { attaching = true; filesOpen = true }
                                },
                            ) { Text(localizedString("mobile.chat_attach")) }
                        }
                        OutlinedTextField(
                            value = draft,
                            onValueChange = viewModel::setDraft,
                            enabled = !sending,
                            label = { Text(localizedString("mobile.chat_input_hint")) },
                            modifier = Modifier.weight(1f).testable("input_chat_body", draft),
                        )
                        Spacer(Modifier.width(8.dp))
                        // ONE predicate for the human and the robot. The
                        // Material `enabled` gates the real button, but
                        // `testableClickable` appends an UNCONDITIONAL
                        // clickable — a second tap mid-flight (or on an
                        // oversized draft) fired send() through the automation
                        // layer, and a message is an attestation: the duplicate
                        // is irreversible. `testableWithHandler` registers for
                        // automation without adding a clickable, and the
                        // handler re-checks the SAME predicate the button uses.
                        Button(
                            onClick = { viewModel.send() },
                            enabled = canSend,
                            modifier = Modifier.testableWithHandler("btn_chat_send", enabled = canSend) {
                                if (canSend) viewModel.send()
                            },
                        ) {
                            Text(
                                if (sending) localizedString("mobile.chat_sending")
                                else localizedString("mobile.chat_send"),
                            )
                        }
                    }
                    // A disabled Send says why, and only then. `sending` has its own word on the button.
                    if (!canSend && !sending) {
                        val why = when {
                            !openRoom -> notOpenWhy
                            draftBytes > MAX_MESSAGE_BYTES -> localizedString("mobile.chat_send_reason_too_long")
                            editing != null -> localizedString("mobile.chat_replace_reason_empty")
                            else -> localizedString("mobile.chat_send_reason_empty")
                        }
                        Text(
                            why,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable(
                                if (editing != null) "txt_chat_save_replace_reason" else "txt_chat_send_reason",
                                why,
                            ),
                        )
                    }
                    // Say the ceiling BEFORE the node refuses at it — the
                    // refusal is correct but arrives after the writing.
                    if (draftBytes > MAX_MESSAGE_BYTES / 2) {
                        val counter = localizedString(
                            "mobile.chat_length_counter",
                            mapOf(
                                "used" to draftBytes.toString(),
                                "max" to MAX_MESSAGE_BYTES.toString(),
                            ),
                        )
                        Text(
                            counter,
                            // Tagged (CSD-091 `chat_length_counter`) so the gate can
                            // read the ceiling BEFORE the node refuses at it.
                            modifier = Modifier.testable("chat_length_counter", counter),
                            fontSize = 10.sp,
                            color = if (draftBytes > MAX_MESSAGE_BYTES) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
    custody?.let { FileCustodyHost(it) }
    flagged?.let { FlaggedItemsHost(it, roomNames, messages, myRoomKey, onClosed = viewModel::refresh) }
    val room = community?.communityId
    // The chat's, not one opening's: an upload goes on when the panel closes, and its line is there when it opens again.
    val filesVm = remember(room, roomFiles == null) { room?.let { roomFiles?.invoke(it) } }
    if (filesOpen && filesVm != null && room != null) {
        // Closing the panel re-reads the room's files, so a file added (or
        // renamed, moved, withdrawn) there shows in the chat at once (Codex, #317).
        val closePanel = { filesOpen = false; attaching = false; openingAttachment = null; viewModel.refreshRoomFiles() }
        val listingDuties by filesVm.viewerDuties.collectAsState()
        LaunchedEffect(openingAttachment) { openingAttachment?.let(filesVm::openAttachment) }
        LaunchedEffect(timeline) { filesVm.follow(timeline.mapNotNull { (it as? ai.ciris.mobile.shared.viewmodels.RoomRow.FileAdded)?.entry }) }
        // NOT a ModalBottomSheet: the Files screen inside opens its own sheets (the file
        // view, its receipt, custody), and a sheet inside a sheet froze the desktop
        // window (Eric, 2026-11-27). RoomPanel keeps every one of those the only sheet.
        ai.ciris.mobile.shared.ui.primitives.RoomPanel(onDismiss = closePanel, tag = "btn_chat_files_close") {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(560.dp).testable("chat_room_files_panel")) {
                ai.ciris.mobile.shared.ui.screens.files.FilesScreen(
                    viewModel = filesVm,
                    custody = custody,
                    moderation = if (onModerateItem == null) null else ai.ciris.mobile.shared.ui.screens.files.FileModeration(
                        isModerator = isModerator(listingDuties ?: viewerDuties, viewModel.messages.value),
                        isReviewer = holdsDuty("review", listingDuties ?: viewerDuties, viewModel.messages.value),
                        onModerateAuthor = { e -> closePanel(); onModerateItem(room, e.authorKeyId) },
                        served = viewModel.flagsHold && roomNames.showsDuties,
                        myKey = myRoomKey,
                    ),
                    // The opened file shows in the panel, not as a sheet over it (2026-11-27).
                    fileViewInline = true,
                    fromBlocked = { e -> behindBlock(e.authorKeyId, null, false) },
                    onPick = if (!attaching) null else ({ e ->
                        viewModel.attach(ai.ciris.mobile.shared.viewmodels.AttachedFile(e.attestationId, e.filename))
                        closePanel()
                    }),
                )
            }
        }
    }
    revealing?.let { m ->
        RevealConfirm(m, onConfirm = { revealing = null; viewModel.reveal(m.itemAttestationId) }, onDismiss = { revealing = null })
    }
    flagging?.let { (m, c) ->
        FlagConfirm(c, onConfirm = { flagging = null; viewModel.flagItem(m.attestationId, c) }, onDismiss = { flagging = null })
    }
    appealing?.let { (m, g) ->
        val item = m.moderation?.itemAttestationId ?: m.attestationId
        AppealConfirm(g, onConfirm = { appealing = null; viewModel.appealFlag(item, g) }, onDismiss = { appealing = null })
    }
    ruling?.let { (m, o) ->
        val item = m.moderation?.itemAttestationId ?: m.attestationId
        RuleConfirm(
            o, alsoModerates = isModerator(viewerDuties, messages),
            onConfirm = { ruling = null; viewModel.ruleOnAppeal(item, o) }, onDismiss = { ruling = null },
        )
    }
    history?.let { h ->
        AttestationHistoryDialog(localizedString("mobile.accord_op_history"), h, viewModel::closeHistory)
    }
}

/**
 * The state the room is in, as CSD-091 names it (`room`), and with it what the page draws. The quiet reads of an open
 * room ([UserChatViewModel.poll]) are not told: the view model does not say that one is out.
 */
private fun chatRoomState(
    loading: Boolean,
    gone: Boolean,
    failed: Boolean,
    reasonId: String?,
    joining: Boolean,
    inviteRefused: Boolean,
    read: Boolean,
    empty: Boolean,
): String = when {
    loading -> "loading"
    gone -> "refused"
    failed -> if (reasonId == null || reasonId == ai.ciris.mobile.shared.viewmodels.CHAT_NO_ANSWER) "error" else "refused"
    // The invitation did not reach them: the node's reason stands above, and nobody is waited for.
    joining && inviteRefused -> "refused"
    joining -> "waiting"
    !read -> "idle"
    empty -> "empty"
    else -> "populated"
}

/** How often a joining pair room asks the node again — the node's own pair-room cadence is 30 s. */
private const val PAIR_RECHECK_MS = 15_000L

/** How often an open room reads its transcript again by itself. */
private const val CHAT_POLL_MS = 5_000L

/** Said in place of a wait's own sentence once it has lasted [ai.ciris.mobile.shared.viewmodels.WAIT_SAYS_MS]. */
const val WAITED_LONG = "mobile.chat_wait_long"

/** Why there is no chat to open with a person, in one sentence: on the chat's screen, and on the row that was pressed. */
@Composable
internal fun lookWords(found: ai.ciris.mobile.shared.api.FoundChat): String = localizedString(lookKey(found.state, found.catchingUp?.reachable))

/** A whole list that is still coming from the person's other device. Said of the list, so never of "this person". */
fun gettingKey(reachable: Boolean?): String = if (reachable == false) "mobile.chats_getting_silent" else "mobile.chats_getting"

fun lookKey(state: ai.ciris.mobile.shared.api.ChatWithPerson, reachable: Boolean? = null): String = when (state) {
    ai.ciris.mobile.shared.api.ChatWithPerson.GETTING_CHATS ->
        if (reachable == false) "mobile.chats_other_device_silent" else "mobile.chats_getting"
    ai.ciris.mobile.shared.api.ChatWithPerson.NONE, ai.ciris.mobile.shared.api.ChatWithPerson.INVITATION_ENDED -> "mobile.chats_none_with_them"
    ai.ciris.mobile.shared.api.ChatWithPerson.WAITING_FOR_DETAILS -> "connect.someone_unproven"
    ai.ciris.mobile.shared.api.ChatWithPerson.INVITED_BY_THEM -> "mobile.contacts_chat_invited"
    else -> "mobile.chats_not_known_with_them"
}

/** The bundle key for each waiting phase's headline and body. Pure, so a test pins every phase to its own words. */
fun pairWaitingKeys(phase: PairPhase): Pair<String, String>? = when (phase) {
    PairPhase.OPEN -> null
    PairPhase.WAITING_FOR_THEM -> "mobile.chat_pair_invited_title" to "mobile.chat_pair_invited_body"
    PairPhase.JOINING -> "mobile.chat_pair_joining_title" to "mobile.chat_pair_joining_body"
    PairPhase.WAITING_FOR_THEIR_SIDE -> "mobile.chat_pair_awaiting_title" to "mobile.chat_pair_awaiting_body"
}

/**
 * A pair room between its two steps (ciris-server 0.5.218, CIRISServer#706):
 * WHO it is waiting on and what happens next, as a StateBlock — never the
 * empty-chat sentence, which would say the room works and nobody has spoken.
 *
 * There is no Withdraw: the server founds a pair room and proposes the other
 * person with the NODE's key, and withdrawing an invitation needs its
 * proposer's own pen (`membership_invites::withdraw` refuses
 * `membership.not_the_proposer`). The body says the invitation stays open
 * until they answer or it lapses, which is what is true.
 */
/**
 * What the node said no with: the bundle's sentence for its reason, and its own words beside it. Never the id itself:
 * where there is neither, that it was refused is what is known.
 */
@Composable
private fun refusalWords(reasonId: String?, detail: String?): List<String> =
    listOfNotNull(reasonSentence(reasonId), detail?.takeIf { it.isNotBlank() })
        .ifEmpty { listOfNotNull(reasonId?.let { localizedString("mobile.setup_apply_refused") }) }

/** The request did not leave, or may not have: what is known, why when the node said, and Try again. */
@Composable
private fun RequestNotice(line: String?, reason: String?, onRetry: () -> Unit) {
    val on = MaterialTheme.colorScheme.onErrorContainer
    Column(modifier = Modifier.padding(10.dp)) {
        listOfNotNull(line, reason).forEach { Text(it, fontSize = 12.sp, color = on) }
        TryAgain(onRetry)
    }
}

@Composable
private fun TryAgain(onRetry: () -> Unit, colour: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onErrorContainer) {
    TextButton(
        onClick = onRetry,
        modifier = Modifier.testableClickable("btn_chat_request_retry") { onRetry() },
    ) { Text(localizedString("mobile.common_try_again"), color = colour) }
}

@Composable
private fun PairWaitingBlock(
    phase: PairPhase,
    who: String,
    looked: ai.ciris.mobile.shared.api.FoundChat?,
    waitedLong: Boolean,
    onLookAgain: () -> Unit,
    onStart: (() -> Unit)? = null,
    instead: String? = null,
    onRetry: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
) {
    val said = instead ?: looked?.let { lookWords(it) } ?: pairWaitingKeys(phase)?.let { (titleKey, bodyKey) ->
        "${localizedString(titleKey, "who", who)}\n${localizedString(if (waitedLong) WAITED_LONG else bodyKey, "who", who)}"
    } ?: return
    val lookAgain = onLookAgain.takeIf { looked != null || waitedLong }
    StateBlock(
        ListState.Empty(message = said, glyph = if (phase == PairPhase.JOINING) GlyphName.SYNC else GlyphName.HOLD),
        tag = "chat_pair_waiting",
        action = if (onRetry == null && onCancel == null && lookAgain == null && onStart == null) null else ({
            Row {
                onRetry?.let { TryAgain(it, MaterialTheme.colorScheme.primary) }
                onStart?.let {
                    TextButton(onClick = it, modifier = Modifier.testableClickable("btn_chat_start") { it() }) {
                        Text(localizedString("mobile.chats_start_confirm"))
                    }
                }
                lookAgain?.let {
                    TextButton(onClick = it, modifier = Modifier.testableClickable("btn_chat_look_again") { it() }) {
                        Text(localizedString("mobile.common_look_again"))
                    }
                }
                onCancel?.let {
                    TextButton(onClick = it, modifier = Modifier.testableClickable("btn_chat_request_cancel") { it() }) {
                        Text(localizedString("mobile.add_device_cancel"))
                    }
                }
            }
        }),
    )
}

/** The chat tag for "Where is this file" on a message row. */
fun chatWhereTag(attestationId: String) = "mi_op_where_$attestationId"

/**
 * The chat row's extra hamburger item: "Where is this file", only on a row
 * that IS a file ([isFileContentType]) and only when the card is wired. The
 * chat plane is text-only today (`chat.unsupported_content_type`), so on a
 * released node this is always empty; the item arrives with the first file row.
 * The room is the message's community room at its cohort.
 */
internal fun chatFileOps(message: CegChatMessage, custody: FileCustodyViewModel?, label: String): List<ExtraOp> {
    val target = chatCustodyTarget(message) ?: return emptyList()
    if (custody == null) return emptyList()
    return listOf(ExtraOp(label, chatWhereTag(message.attestationId)) { custody.open(target) })
}

/** Pure: the custody query for a chat row, or null when the row is not a file. */
fun chatCustodyTarget(message: CegChatMessage): CustodyTarget? =
    if (!isFileContentType(message.contentType)) null
    else CustodyTarget(message.attestationId, message.cohortScope, message.communityId, null)

// ═════════════════════════════════════════════════════════════════════════════
// One message = one attestation card
// ═════════════════════════════════════════════════════════════════════════════

/**
 * A `system` or `error` entry: centred, in sequence, never a toast (#37).
 *
 * The text comes from `chatEntryText`, which looks up `message_id` and falls
 * back to the server's English in `body` — never to a blank line and never to
 * the raw key. A transcript that silently drops an event is worse than one
 * carrying an untranslated sentence, and a raw dotted key on screen is
 * CIRISClient#34.
 */
/**
 * Someone added a file to the room. Drawn in the transcript at the time the
 * file's own entry was signed, in the same quiet style as the node's notes,
 * with Open when this room has a files panel. The node sends no such event:
 * the row is the room's drive entry (RoomTimeline.kt).
 */
/** A file's row offers its content: it is not held, or this viewer can choose to see it. */
internal fun fileOpens(entry: ai.ciris.mobile.shared.models.drive.DriveEntry): Boolean =
    !isHeld(entry.unopenedReason, entry.moderation) || canReveal(entry.unopenedReason, entry.moderation)

@Composable
private fun FileAddedRow(
    row: ai.ciris.mobile.shared.viewmodels.RoomRow.FileAdded,
    names: RoomNames,
    onOpen: ((String) -> Unit)?,
) {
    val author = senderText(names.resolve(row.entry.authorKeyId, null, row.mine))
    val name = ai.ciris.mobile.shared.ui.screens.files.driveEntryTitle(row.entry)
    // Held behind a moderator's notice: said on the row, as the files panel says it.
    val held = heldWords(row.entry.unopenedReason, row.entry.moderation, file = true)?.sentence { k, p -> localizedString(k, p) }
    val added = if (row.entry.nameUnread && !row.mine) {
        localizedString("mobile.chat_file_added_unread", "who", author)
    } else if (row.mine && row.entry.nameUnread) {
        // No sentence says "you added a file" without its name: who, and then why there is none.
        if (held == null) localizedString("mobile.chat_you") + " · " + name else localizedString("mobile.chat_you")
    } else if (row.mine) {
        localizedString("mobile.chat_file_added_you", "name", name)
    } else {
        localizedString("mobile.chat_file_added", mapOf("who" to author, "name" to name))
    }
    val text = listOfNotNull(added, held).joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth()
            .testable("note_chat_file_added.${row.entry.attestationId}", text),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false).padding(vertical = 6.dp),
        )
        if (onOpen != null) {
            TextButton(
                onClick = { onOpen(row.entry.attestationId) },
                modifier = Modifier.testableClickable("btn_chat_file_added_open.${row.entry.attestationId}") {
                    onOpen(row.entry.attestationId)
                },
            ) { Text(localizedString("mobile.chat_attachment_open"), fontSize = 12.sp) }
        }
    }
}

/** A sender's name where one is known, else "Member {short key}" so the line reads as a person (CSD-110 section 2.3). */
@Composable
private fun senderText(n: ai.ciris.mobile.shared.models.chat.RoomName): String =
    n.name ?: localizedString("mobile.chat_sender_unnamed", "key", n.shortKey)

/** The tags of a held, unsent message (CSD-091 `unsent`, `unsent_retry`, `unsent_remove`), keyed by its local id. */
internal object ChatUnsentTags {
    fun row(id: String) = "txt_chat_unsent.$id"
    fun retry(id: String) = "btn_chat_unsent_retry.$id"
    fun remove(id: String) = "btn_chat_unsent_remove.$id"
}

/**
 * A message the node did not take (CIRISClient#371): its words, "Not sent" and the node's reason, and the
 * two things a person can do. While it is being tried it reads "Sending…" and offers neither.
 */
@Composable
private fun UnsentRow(
    u: ai.ciris.mobile.shared.viewmodels.UnsentMessage,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    /** The room can take a message now; [notOpenWhy] says why it can't. */
    open: Boolean,
    notOpenWhy: String,
) {
    val state = localizedString(if (u.sending) "mobile.chat_sending" else "mobile.chat_not_sent")
    val reason = reasonSentence(u.reasonId) ?: u.detail.orEmpty()
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (u.sending) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).testable(ChatUnsentTags.row(u.id), listOf("$state: ${u.body}", if (u.sending) "" else reason).filter { it.isNotBlank() }.joinToString(" ")),
    ) {
        val ink = if (u.sending) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onErrorContainer
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            if (u.body.isNotEmpty()) Text(u.body, fontSize = 14.sp, color = ink)
            u.attached?.let { f ->
                Text(localizedString("mobile.chat_attached", "name", f.name ?: localizedString("mobile.files_untitled")), fontSize = 12.sp, color = ink)
            }
            Text(state, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = ink)
            // Why, in the node's words for its reason; not while it is still being tried.
            if (!u.sending && reason.isNotBlank()) Text(reason, fontSize = 11.sp, color = ink.copy(alpha = 0.85f))
            if (!u.sending) {
                Row {
                    if (canRetry) {
                        TextButton(
                            onClick = onRetry,
                            enabled = open,
                            modifier = Modifier.testableWithHandler(ChatUnsentTags.retry(u.id), enabled = open) { if (open) onRetry() },
                        ) { Text(localizedString("mobile.common_try_again")) }
                    }
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.testableClickable(ChatUnsentTags.remove(u.id)) { onRemove() },
                    ) { Text(localizedString("mobile.common_remove")) }
                }
                if (canRetry) OffReason(ChatUnsentTags.retry(u.id), off = !open, reason = notOpenWhy)
            }
        }
    }
}

@Composable
private fun CallNoteRow(message: CegChatMessage, names: RoomNames) {
    val who = if (message.mine) localizedString("mobile.chat_you")
              else senderText(names.resolve(message.speakerKeyId, message.authorPerson, message.mine, message.authorName))
    val text = localizedString("mobile.call_notice", "who", who)
    Row(
        modifier = Modifier.fillMaxWidth().testable("note_chat_call.${message.attestationId}", text),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(0.86f).padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun SystemNoteRow(message: CegChatMessage) {
    // localizedString is @Composable, so the lookup happens HERE and the pure
    // helper receives the result. Keeping chatEntryText free of Compose is what
    // lets its fallback rules — id, then body, never a blank line and never the
    // raw key — be unit-tested without composing anything.
    val localized = message.messageId?.let { localizedString(it) }
    // A note whose body did not open asks for its token's sentence by key;
    // answer THAT key with that sentence, not with the message_id's.
    val locked = unopenedText(message)
    val lockedSentence = locked?.sentence { k, p -> localizedString(k, p) }
    val text = chatEntryText(message) { key -> if (key == locked?.key) lockedSentence else localized }
    val isError = message.kind == CegChatMessage.KIND_ERROR
    Row(
        modifier = Modifier.fillMaxWidth()
            .testable("chat_note_${message.attestationId}", text),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            color = if (isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(0.86f).padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun MessageRow(
    message: CegChatMessage,
    /** The words, or the file's name, of the message this one answers; null where it answers none, or none is known. */
    answers: String?,
    detailsOpen: Boolean,
    onOp: (AttOp) -> Unit,
    extraOps: List<ExtraOp> = emptyList(),
    onOpenAttachment: ((String) -> Unit)? = null,
    onReveal: (ai.ciris.mobile.shared.models.chat.RoomModeration) -> Unit = {},
    /** Have it held again, for this viewer alone; null where the device doesn't take that back. */
    onHide: ((ai.ciris.mobile.shared.models.chat.RoomModeration) -> Unit)? = null,
    names: RoomNames,
    /** 0.6 retired the history route: the control is not drawn, rather than answering with a one-row record. */
    hideHistory: Boolean = false,
) {
    val badge = localizedString("mobile.chat_badge_message")
    // WHO SAID IT is the header (CIRISClient#406): the message card's header was the 64-hex row hash, a
    // debug id in the headline. The id is kept for tags and stays in the details the card opens.
    // `mine` follows the AUTHOR (the server derives it from the same envelope field), so this stays
    // correct now that the attester is the node. AN AGENT IS NOT ITS OWNER (#37): an own-agent row can
    // carry mine=true; labelling it "You" would attribute a machine's words to a human.
    val sender = when (presentationOf(message)) {
        Presentation.OwnMessage -> localizedString("mobile.chat_you")
        Presentation.OwnAgentMessage -> localizedString("mobile.chat_your_agent")
        Presentation.OtherAgentMessage -> localizedString("mobile.chat_an_agent")
        // Directory resolution is still in flight. Neutral, and NOT a fallback to a person's name.
        Presentation.UnresolvedAuthorMessage -> localizedString("mobile.chat_resolving_author")
        else ->
            if (message.author?.isNotBlank() == true) {
                senderText(names.resolve(message.speakerKeyId, message.authorPerson, message.mine, message.authorName))
            } else {
                localizedString("mobile.chat_them")
            }
    }
    val att = Attestation(
        id = message.attestationId,
        kind = AttKind.Message,
        status = message.status.toAttStatus(),
        badge = badge,
        // The one varying metadata line: who is speaking, and the content type
        // when it is not the default. The BODY is not put here — it belongs in
        // the readable slot, not the mono metadata line.
        dimension = message.contentType.takeIf { it.isNotBlank() && it != "text/plain" },
        // TWO AXES, both stated. The node signed it; the human wrote it. Reading
        // the sender off `attesting_key_id` would label every message — yours and
        // theirs — with the box that carried it.
        attesterKeyId = message.attestingKeyId.takeIf { it.isNotBlank() },
        authorKeyId = message.author?.takeIf { it.isNotBlank() },
        // When it was written, as a person reads a time (ceg.messageTime); the instant stays in the details.
        timestamp = message.assertedAt.takeIf { it.isNotBlank() }?.let { ai.ciris.mobile.shared.ceg.messageTime(it) },
        headline = sender,
        // A message this person sent was carried by one of their own devices: "your device", never its key.
        attesterIsOwnDevice = message.mine,
        supersededBy = message.statusAttestationId,
        allowedOps = message.viewerOps?.mapNotNull {
            when (it) {
                "supersede" -> AttOp.Supersede
                "withdraw" -> AttOp.Withdraw
                "recant" -> AttOp.Recant
                else -> null
            }
        }?.toSet(),
        hiddenOps = if (hideHistory) setOf(AttOp.History) else emptySet(),
    )
    Row(
        // THE TEXT, NOT JUST THE TAG (CIRISClient#27, one surface later).
        // /tree reports a tagged element's `text`, and a bubble with a tag and
        // no text tells automation that a message EXISTS while withholding what
        // it says — so "did the reply arrive, and is it the right one?" is still
        // unanswerable. InteractScreen already passes message.text for exactly
        // this reason; the user-to-user transcript did not.
        modifier = Modifier.fillMaxWidth()
            .testable("chat_msg_${message.attestationId}", message.body),
        horizontalArrangement = if (message.mine) Arrangement.End else Arrangement.Start,
    ) {
        Box(modifier = Modifier.fillMaxWidth(0.94f)) {
            AttestationCard(
                att = att,
                // `mine` IS the viewer's authority over this row — the op gate
                // re-checks and the node 403s anyway, so this is a hint, not a
                // permission.
                viewer = ViewerAuthority(isHolder = message.mine),
                onOp = onOp,
                extraOps = extraOps,
                // MODERATION IS A DUTY, NOT A ROLE (CIRISServer 6d6239b): read off the live chain, never
                // off author_role. Drawn BESIDE the author, on the header line (CSD-091; CIRISClient#414:
                // it sat on a line of its own), and in a room of more than two only: a two-person chat
                // has no one to moderate (CIRISClient#406).
                headlineTrailing = if (message.moderates && names.showsDuties) {
                    {
                        // Its own element, tagged (CSD-091 `chat_msg_duty_badge_<id>`): the duty the node
                        // resolved from the live chain, readable by the gate without parsing the author line.
                        val duty = localizedString("mobile.chat_moderator_badge")
                        Text(
                            duty,
                            fontSize = 10.sp,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("chat_msg_duty_badge_${message.attestationId}", duty),
                        )
                    }
                } else null,
            ) {
                Spacer(Modifier.height(2.dp))
                // What it answers, said before what it says (0.6 `reply_to`).
                if (message.isLive && !message.replyTo.isNullOrBlank()) {
                    val to = if (answers != null) localizedString("mobile.chat_reply_to", "words", answers) else localizedString("mobile.chat_reply_to_missing")
                    Text(
                        to,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_chat_reply_to.${message.attestationId}", to),
                    )
                }
                // A row whose body did not open is NOT a row that says nothing
                // (0.5.218, CIRISServer#602): the token picks the sentence, the
                // substrate's detail sits under it, and the tag carries the
                // sentence so the gate sees a locked row rather than a blank.
                val locked = unopenedText(message)
                if (locked == null) {
                    // A message that carries only a file (0.6) has no words to draw.
                    if (message.body.isNotEmpty() || message.file == null) Text(message.body, fontSize = 14.sp)
                    message.file?.let { f ->
                        val file = listOf(f.name, inlineFileSize(f.size)).filter { it.isNotBlank() }.joinToString(" · ")
                        Text(
                            file,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_chat_inline_file.${message.attestationId}", file),
                        )
                    }
                } else {
                    val sentence = locked.sentence { k, p -> localizedString(k, p) }
                    Column(Modifier.testable("chat_msg_unopened_${message.attestationId}", sentence)) {
                        Text(sentence, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        locked.detail?.let {
                            Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                        }
                    }
                }
                val choice = canReveal(message.unopenedReason, message.moderation)
                message.attachment?.let { file ->
                    // What a held message carries opens only where the message does.
                    if (onOpenAttachment != null && (choice || !isHeld(message.unopenedReason, message.moderation))) {
                        TextButton(
                            onClick = { onOpenAttachment(file) },
                            modifier = Modifier.testableClickable("btn_chat_attachment_${message.attestationId}") { onOpenAttachment(file) },
                        ) { Text(localizedString("mobile.chat_attachment_open")) }
                    }
                }
                message.moderation?.let { m ->
                    moderationNote(m, saidAbove = locked?.held != null && locked.held.key != "mobile.chat_unopened_withheld_by_moderation")?.let { note ->
                        Text(
                            note,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("chat_moderation_note_${message.attestationId}", note),
                        )
                    }
                    if (choice) {
                        TextButton(
                            onClick = { onReveal(m) },
                            modifier = Modifier.testableClickable("btn_moderation_reveal_${message.attestationId}") { onReveal(m) },
                        ) { Text(localizedString("mobile.moderation_reveal")) }
                    }
                    if (onHide != null && m.shownByChoice) {
                        TextButton(
                            onClick = { onHide(m) },
                            modifier = Modifier.testableClickable("btn_chat_hide_again.${message.attestationId}") { onHide(m) },
                        ) { Text(localizedString("mobile.moderation_hide_again")) }
                    }
                }
                if (detailsOpen) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        localizedString(
                            "mobile.chat_details",
                            mapOf(
                                "type" to message.attestationType,
                                "scope" to message.cohortScope,
                                "status" to message.status,
                            ),
                        ),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // The keys themselves, for anyone verifying (CIRISClient#373):
                    // names go in the row, the full ids live here.
                    listOfNotNull(message.author?.takeIf { it.isNotBlank() }, message.attestingKeyId.takeIf { it.isNotBlank() })
                        .distinct().forEach { key ->
                            Text(
                                key,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    message.statusAttestationId?.let { composer ->
                        Text(
                            localizedString("mobile.chat_details_composer", "id", composer),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (message.subjectKeyIds.isNotEmpty()) {
                        Text(
                            localizedString(
                                "mobile.chat_details_subjects",
                                "ids",
                                message.subjectKeyIds.joinToString(", ") { ai.ciris.mobile.shared.ceg.personName(it) },
                            ),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The server's folded status → the card's standing.
 *
 * The vocabulary is persist's own (`memory_api`'s CEG projection uses the same
 * four tokens), so this is a rename, not a reinterpretation. An unrecognised
 * token maps to [AttStatus.Active] rather than being dropped: a message whose
 * status this client does not know is still a message that was said.
 */
private fun String.toAttStatus(): AttStatus = when (this) {
    CegChatMessage.STATUS_WITHDRAWN -> AttStatus.Withdrawn
    CegChatMessage.STATUS_SUPERSEDED -> AttStatus.Superseded
    CegChatMessage.STATUS_RECANTED -> AttStatus.Recanted
    else -> AttStatus.Active
}

/** The viewer's moderation standing in this room: the node's word when it gives one, else the viewer's own messages. */
internal fun isModerator(viewerDuties: List<String>?, messages: List<CegChatMessage>): Boolean =
    holdsDuty("moderate", viewerDuties, messages)

/** Whether the viewer holds [duty] in this room: the node's word when it gives one, else the viewer's own messages. */
internal fun holdsDuty(duty: String, viewerDuties: List<String>?, messages: List<CegChatMessage>): Boolean =
    viewerDuties?.contains(duty) ?: messages.any { it.mine && duty in it.authorDuties }

private fun flagItemTag(contentClass: String, id: String) = "mi_chat_flag_${contentClass}_$id"

/** The two classes a room moderator flags an item with (CIRISServer `content_class`). */
internal const val FLAG_REPORTED = "reported"
internal const val FLAG_INFOHAZARD = "infohazard"

/**
 * The classes a moderator may still flag an item with, given the flag that is
 * live on it. A class is offered only where flagging it changes what readers
 * see: the live class again signs nothing, and `reported` under a live
 * `infohazard` signs a row nobody sees, because the more severe class leads
 * (CIRISServer 0.5.246). To move down a moderator clears, then flags.
 */
internal fun flagClassesOffered(live: String?): List<String> = when (live) {
    null -> listOf(FLAG_REPORTED, FLAG_INFOHAZARD)
    FLAG_INFOHAZARD -> emptyList()
    else -> listOf(FLAG_INFOHAZARD)
}

internal data class ModerationLabels(
    val moderate: String,
    val flagReported: String,
    val flagInfohazard: String,
    val clearFlag: String,
    val report: String,
    val onlyModerator: String,
    val reportUnavailable: String,
    /** One label per [APPEAL_GROUNDS], in that order; empty where appeals are not offered. */
    val appeal: List<String> = emptyList(),
    /** One label per [APPEAL_OUTCOMES], in that order. */
    val rule: List<String> = emptyList(),
    /** 0.6: "This node doesn't offer this yet." */
    val notOnThisNode: String = "",
)

/**
 * A message's moderation items (CSD-065), on someone else's message.
 *
 * A room moderator FLAGS THE MESSAGE (0.5.246, `…/items/{id}/flag`): as
 * `reported` or `infohazard`, each behind a confirm, and clears a live flag in
 * one step. Those are drawn only for a holder of `moderate`: the node refuses
 * anyone else, and a member has no use for a list of what they may not do. The
 * class that is already live is not offered again, since flagging it twice
 * signs nothing. Before 0.5.246 "flag" went to `/v1/safety/flag` on the
 * author's key, signed by the node, which a room's readers ignore.
 *
 * APPEALS (0.5.246, CC 4.5.5). The AUTHOR of a flagged message, or a reviewer of
 * the room, appeals the flag under one of three grounds; that is the one thing
 * drawn on the viewer's own message. It is hidden while an appeal is already
 * filed and offered again after a ruling that left the flag. While one is filed,
 * a holder of `review` rules on it: the flag stays, stays with the appeal right
 * in part, or is lifted. Each is behind a confirm.
 *
 * A moderator also moderates the AUTHOR (a ModerationEvent acts on a key), from
 * the Moderation screen's form. Anyone could report the message to the room's
 * moderators once the route exists (CIRISServer#665), so that item is drawn
 * unavailable with its blocker.
 */
internal fun chatModerationOps(
    message: CegChatMessage,
    isModerator: Boolean,
    onModerate: ((String, String) -> Unit)?,
    labels: ModerationLabels,
    onFlag: ((CegChatMessage, String) -> Unit)? = null,
    onClearFlag: ((CegChatMessage) -> Unit)? = null,
    isReviewer: Boolean = false,
    onAppeal: ((CegChatMessage, String) -> Unit)? = null,
    onRule: ((CegChatMessage, String) -> Unit)? = null,
    /** A 0.6 node: what is offered goes by [held], and a control for a route that isn't there is hidden, not greyed. */
    edition2: Boolean = false,
    /** A 0.6 device that holds a flagged message back for its room (`room:moderation`), in a room of more than two. */
    held: Boolean = false,
    /** The viewer's own key in this room: on 0.6 a flag is cleared by whoever set it. */
    myKey: String? = null,
): List<ExtraOp> {
    if (message.isSystemEntry) return emptyList()
    val id = message.attestationId
    // On 0.6 a moderator flags and clears, where the device says that a flag holds something. It has no appeal, nobody
    // moderates an author there, and a report to the room is not offered (CIRISClient#512).
    if (edition2) {
        if (!held || !isModerator || message.mine || message.isCallRow) return emptyList()
        return buildList {
            if (onFlag != null && message.isLive && message.moderation?.flag == null) {
                add(ExtraOp(labels.flagInfohazard, flagItemTag(FLAG_INFOHAZARD, id)) { onFlag(message, FLAG_INFOHAZARD) })
            }
            if (onClearFlag != null && message.moderation?.heldBy(myKey) == true) {
                add(ExtraOp(labels.clearFlag, "mi_chat_clear_flag_$id") { onClearFlag(message) })
            }
        }
    }
    val live = message.moderation?.flag
    val filed = message.moderation?.reconsideration == "filed"
    val appeals = buildList {
        if (live != null && !filed && onAppeal != null && (message.mine || isReviewer)) {
            APPEAL_GROUNDS.zip(labels.appeal).forEach { (g, label) ->
                add(ExtraOp(label, "mi_chat_appeal_${g}_$id") { onAppeal(message, g) })
            }
        }
        if (live != null && filed && isReviewer && onRule != null) {
            APPEAL_OUTCOMES.zip(labels.rule).forEach { (o, label) ->
                add(ExtraOp(label, "mi_chat_rule_${o}_$id") { onRule(message, o) })
            }
        }
    }
    if (message.mine) return appeals
    val author = message.author?.takeIf { it.isNotBlank() } ?: message.attestingKeyId
    val room = message.communityId
    return appeals + buildList {
        if (onModerate != null) {
            val why = if (isModerator) null else labels.onlyModerator
            add(ExtraOp(labels.moderate, "mi_chat_moderate_$id", unavailable = why) { onModerate(room, author) })
        }
        if (isModerator && onFlag != null) {
            for (c in flagClassesOffered(live)) {
                val label = if (c == FLAG_REPORTED) labels.flagReported else labels.flagInfohazard
                add(ExtraOp(label, flagItemTag(c, id)) { onFlag(message, c) })
            }
        }
        if (isModerator && onClearFlag != null && live != null) {
            add(ExtraOp(labels.clearFlag, "mi_chat_clear_flag_$id") { onClearFlag(message) })
        }
        add(ExtraOp(labels.report, "mi_chat_report_${message.attestationId}", unavailable = labels.reportUnavailable) {})
    }
}

/**
 * Withdraw and recant take ONE step, and the optional reason code lives here, in
 * the message's own menu, not in a sheet: the plain item sends no reason, and each
 * code is an item of its own (`mi_chat_withdraw_<code>_<id>`). Edition 2 reads no
 * reason from either op, so it offers none.
 */
internal fun chatReasonOps(
    message: CegChatMessage,
    edition2: Boolean,
    withdrawAs: Map<String, String>,
    recantAs: Map<String, String>,
    onRevise: (op: String, reason: String) -> Unit,
): List<ExtraOp> {
    if (edition2 || message.isSystemEntry) return emptyList()
    val ops = message.viewerOps ?: return emptyList()
    val id = message.attestationId
    return buildList {
        if ("withdraw" in ops) ChatRevisionReason.WITHDRAW.filter { it != "unspecified" }.forEach { r ->
            add(ExtraOp(withdrawAs[r] ?: r, "mi_chat_withdraw_${r}_$id") { onRevise("withdraw", r) })
        }
        if ("recant" in ops) ChatRevisionReason.RECANT.filter { it != "unspecified" }.forEach { r ->
            add(ExtraOp(recantAs[r] ?: r, "mi_chat_recant_${r}_$id") { onRevise("recant", r) })
        }
    }
}

/** The line in the place of what a blocked person wrote, by the row it stands for (CSD-091 `blocked`, `blocked_show`). */
internal object ChatBlockedTags {
    fun line(key: String) = "txt_chat_blocked.$key"
    fun show(key: String) = "btn_chat_blocked_show.$key"
}

/** Whether [row] was written by somebody this device refuses. The device's own notes and a call's line are nobody's words. */
private fun rowBehindBlock(row: ai.ciris.mobile.shared.viewmodels.RoomRow, by: (String, String?, Boolean) -> Boolean): Boolean = when (row) {
    is ai.ciris.mobile.shared.viewmodels.RoomRow.FileAdded -> by(row.entry.authorKeyId, null, row.mine)
    is ai.ciris.mobile.shared.viewmodels.RoomRow.Message ->
        !row.message.isSystemEntry && !row.message.isCallRow && !row.message.isWordless && by(row.message.speakerKeyId, row.message.authorPerson, row.message.mine)
}

private fun hiddenRow(row: ai.ciris.mobile.shared.viewmodels.RoomRow, by: (String, String?, Boolean) -> Boolean, opened: Set<String>): Boolean =
    row.key !in opened && rowBehindBlock(row, by)

/** Block the author of a message in a group, from its own menu. Only somebody the device can name as a person, and never oneself. */
internal fun chatBlockOps(message: CegChatMessage, person: String?, label: (String) -> String, onBlock: ((String) -> Unit)?): List<ExtraOp> =
    if (onBlock == null || person == null || message.mine || message.isSystemEntry) emptyList()
    else listOf(ExtraOp(label(person), "mi_chat_block_${message.attestationId}") { onBlock(person) })

/** What a chat offers besides its main acts. Drawn only where there is something in it. */
@Composable
private fun ChatMoreMenu(blockPerson: String?, onBlock: (String) -> Unit, onFlagged: (() -> Unit)?) {
    if (blockPerson == null && onFlagged == null) return
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testableClickable("btn_chat_more") { open = true }) {
            Icon(CIRISIcons.moreVert, contentDescription = localizedString("mobile.chat_more"))
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            onFlagged?.let { act ->
                val go = { open = false; act() }
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(localizedString("mobile.flagged_title")) },
                    onClick = go,
                    modifier = Modifier.testableClickable("btn_chat_flagged") { go() },
                )
            }
            blockPerson?.let { person ->
                val go = { open = false; onBlock(person) }
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(ai.ciris.mobile.shared.ui.components.blockLabel(person)) },
                    onClick = go,
                    modifier = Modifier.testableClickable("btn_chat_block") { go() },
                )
            }
        }
    }
}

/** A file's size for the line under a message: bytes, KB or MB, with no words to translate. */
internal fun inlineFileSize(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}

/**
 * Whether Leave is drawn on the chat (CSD-091 `leave`): wherever the screen can leave ([canLeave]: not the
 * chat beside a call), once the room is resolved, and not after the node said the person is out of it.
 * The same for a two-person chat and a room of more: a person can always leave a room (CIRISServer#1071).
 */
internal fun chatLeaveOffered(canLeave: Boolean, roomResolved: Boolean, roomGone: String?): Boolean =
    canLeave && roomResolved && roomGone == null

/**
 * Whether Call is drawn on the chat of a room on a node with calls (CSD-134 section 3): a public room has none, and the
 * room's own row says which it is. A room of more than two has its Call once that row is read; where it could not be
 * read, or the node has no such row, Call is there and the call's page says what the node answers.
 */
internal fun chatCallOffered(isRoom: Boolean, roster: RoomRosterRead): Boolean = when (roster) {
    is RoomRosterRead.Known -> roster.room.isPrivate != false
    RoomRosterRead.Loading -> !isRoom
    RoomRosterRead.NotAsked, RoomRosterRead.Failed -> true
}
