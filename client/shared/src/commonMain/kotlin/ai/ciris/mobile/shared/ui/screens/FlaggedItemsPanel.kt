package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.FlaggedItem
import ai.ciris.mobile.shared.models.chat.ItemFlag
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.contentClassWordKey
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.refusalSentence
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.viewmodels.ClearNote
import ai.ciris.mobile.shared.viewmodels.FlaggedItemsViewModel
import ai.ciris.mobile.shared.viewmodels.FlagsRead
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.datetime.Instant

/** Tags of what is flagged in a chat (CSD-153). */
object FlaggedTags {
    const val SHEET = "sheet_flagged_items"
    /** Its text is the state's name. */
    const val STATE = "state_flagged_items_list"
    const val REFRESH = "btn_flagged_items_refresh"
    const val CLOSE = "btn_flagged_items_close"
    const val NOTE = "txt_flagged_items_note"
    fun row(id: String) = "row_flagged_items_item.$id"
    fun flag(id: String) = "txt_flagged_items_flag.$id"
    fun clear(id: String) = "btn_flagged_items_clear.$id"
}

/**
 * Everything flagged in the chat that is open, over it: who flagged what, when, and whether it still holds. A moderator
 * takes back their own flag here, also on a message they chose to see, whose row no longer says who flagged it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlaggedItemsHost(
    viewModel: FlaggedItemsViewModel,
    names: RoomNames,
    messages: List<CegChatMessage>,
    /** The viewer's own key in this room. */
    myKey: String?,
    /** The list was closed, and a flag may have been taken back: the chat is read again. */
    onClosed: () -> Unit,
) {
    val room by viewModel.room.collectAsState()
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    if (room == null) return
    val close = { viewModel.close(); onClosed() }
    val t = CirisTheme.tokens
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.ground,
        contentColor = t.ink,
        dragHandle = null,
        modifier = Modifier.testable(FlaggedTags.SHEET),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp).navigationBarsPadding(),
        ) { FlaggedItems(viewModel, names, messages, myKey, close) }
    }
}

@Composable
internal fun FlaggedItems(
    viewModel: FlaggedItemsViewModel,
    names: RoomNames,
    messages: List<CegChatMessage>,
    myKey: String?,
    onClose: () -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val read by viewModel.read.collectAsState()
    val clearing by viewModel.clearing.collectAsState()
    val note by viewModel.note.collectAsState()
    Column(Modifier.fillMaxWidth().testable(FlaggedTags.STATE, flagsState(read)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(localizedString("mobile.flagged_title"), style = type.title, color = t.ink)
        note?.let {
            val said = when (it) {
                is ClearNote.Refused -> refusalSentence(it.reasonId, null)
                ClearNote.NotKnown -> localizedString("mobile.data_act_no_answer")
            }
            Text(said, style = type.body, color = t.danger, modifier = Modifier.testable(FlaggedTags.NOTE, said))
        }
        when (val r = read) {
            FlagsRead.Loading -> StateBlock(ListState.Loading, tag = "state_flagged_items_list__loading", inline = true)
            is FlagsRead.Failed -> ReadFailureBlock(r.failure, tagPrefix = "state_flagged_items_list_", refusedTag = "state_flagged_items_list__refused", inline = true)
            is FlagsRead.Loaded -> if (r.items.isEmpty()) {
                StateBlock(ListState.Empty(localizedString("mobile.flagged_none"), glyph = GlyphName.INFO), tag = "state_flagged_items_list__empty", inline = true)
            } else for (item in r.items) FlaggedRow(item, names, messages, myKey, clearing) { viewModel.clear(item) }
        }
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CirisTextButton(localizedString("common_close"), tag = FlaggedTags.CLOSE, onClick = onClose)
            CirisTextButton(localizedString("mobile.common_refresh"), tag = FlaggedTags.REFRESH, onClick = viewModel::refresh, enabled = read != FlagsRead.Loading && !clearing)
        }
    }
}

private fun flagsState(read: FlagsRead): String = when (read) {
    FlagsRead.Loading -> "loading"
    is FlagsRead.Failed -> read.failure.stateWord()
    is FlagsRead.Loaded -> if (read.items.isEmpty()) "empty" else "populated"
}

/** One flagged item: whose message it is, and each flag on it. Its words are not here: they are behind the flag. */
@Composable
private fun FlaggedRow(
    item: FlaggedItem,
    names: RoomNames,
    messages: List<CegChatMessage>,
    myKey: String?,
    clearing: Boolean,
    onClear: () -> Unit,
) {
    val id = item.itemAttestationId
    val message = messages.firstOrNull { it.attestationId == id }
    val title = when {
        message == null -> localizedString("mobile.flagged_item")
        message.mine -> localizedString("mobile.flagged_message_yours")
        else -> localizedString("mobile.flagged_message_by", "who", whoIs(names, message.speakerKeyId, message.authorPerson, message.authorName))
    }
    ItemRow(
        glyph = GlyphName.INFO,
        title = title,
        meta = null,
        secondary = localizedString(if (item.held) "mobile.flagged_held" else "mobile.flagged_not_held"),
        flags = item.flags.mapIndexed { i, f -> RowFlag(flagLine(f, names, myKey), tag = FlaggedTags.flag("${id}_$i"), tone = if (f.stands) Tone.INK else Tone.DIM) },
        tag = FlaggedTags.row(id),
        controls = if (!item.clearedBy(myKey)) null else ({
            CirisTextButton(localizedString("mobile.moderation_clear_flag"), tag = FlaggedTags.clear(id), onClick = onClear, enabled = !clearing)
        }),
        onClick = null,
    )
}

@Composable
private fun flagLine(f: ItemFlag, names: RoomNames, myKey: String?): String {
    val word = localizedString(contentClassWordKey(f.contentClass) ?: "mobile.moderation_flag_reported")
    val said = if (f.flaggedBy == myKey) localizedString("mobile.flagged_by_you", "flag", word)
    else localizedString("mobile.flagged_by", mapOf("who" to whoIs(names, f.flaggedBy, null, null), "flag" to word))
    val at = f.assertedAtMs.takeIf { it > 0 }?.let { formatDate(Instant.fromEpochMilliseconds(it)) }
    val end = when {
        f.cleared -> localizedString("mobile.flagged_cleared")
        !f.byModerator -> localizedString("mobile.flagged_no_duty")
        else -> null
    }
    val line = listOfNotNull(said, end).joinToString(" ")
    return if (at == null) line else "$at · $line"
}

@Composable
private fun whoIs(names: RoomNames, key: String, person: String?, served: String?): String =
    names.resolve(key, person, served = served).let { it.name ?: localizedString("mobile.chat_sender_unnamed", "key", it.shortKey) }
