package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.oneAfterTheOther
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.BlockPanel
import ai.ciris.mobile.shared.viewmodels.BlockPersonViewModel
import ai.ciris.mobile.shared.viewmodels.BlockStage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Tags of the block panel (CSD-152). */
object BlockTags {
    const val SHEET = "sheet_block_person"
    /** Its text is the state's name. */
    const val STATE = "state_block_person_panel"
    const val TITLE = "txt_block_person_title"
    const val STOPS = "txt_block_person_stops"
    const val NOT_STOPPED = "txt_block_person_not_stopped"
    const val TOGETHER = "txt_block_person_together"
    const val SEEN = "txt_block_person_seen"
    const val ELSEWHERE = "txt_block_person_elsewhere"
    const val WAY_BACK = "txt_block_person_way_back"
    const val LEFT = "txt_block_person_left"
    const val NOT_LEFT = "txt_block_person_not_left"
    const val HELD = "txt_block_person_held"
    const val OUTCOME = "txt_block_person_outcome"
    const val BLOCK = "btn_block_person_block"
    const val UNBLOCK = "btn_block_person_unblock"
    const val CLOSE = "btn_block_person_close"
}

/**
 * The app's one block panel, for whichever page a person is met on: their details in People, a chat, a contact request.
 * Null where the page is drawn without it (a picker, most tests), and nothing is offered.
 */
val LocalBlockPerson = staticCompositionLocalOf<BlockPersonViewModel?> { null }

/** Where blocking can be offered: the panel, on a device that says it refuses a blocked person. */
@Composable
fun blockingOffered(): BlockPersonViewModel? = LocalBlockPerson.current?.takeIf { it.served() }

/** Whom this device refuses now. The page asks about the [people] it draws, once each time they change. Empty where blocking isn't served. */
@Composable
fun blockedPeople(people: Set<String>): Set<String> {
    val vm = blockingOffered() ?: return emptySet()
    LaunchedEffect(vm, people) { vm.look(people) }
    val unread = blockNotKnown(people)
    LaunchedEffect(vm, unread, people) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (unread) {
            pace.pause(UNREAD_AGAIN_MS)
            vm.look(people)?.join()
        }
    }
    return vm.blocked.collectAsState().value
}

/** How soon a device that gave no answer is asked again. */
private const val UNREAD_AGAIN_MS = 10_000L

/** Whether it can't be told of one of [people], now, that they are blocked or not: the device gave no answer. */
@Composable
fun blockNotKnown(people: Set<String>): Boolean =
    blockingOffered()?.unread.readOr(emptySet()).any { it == BlockPersonViewModel.EVERYBODY || it in people }

/** This device refuses [person]. Read only: the page has asked with [blockedPeople]. */
@Composable
fun blockedHere(person: String?): Boolean {
    val vm = blockingOffered() ?: return false
    return person != null && person in vm.blocked.collectAsState().value
}

/** The act's own word for a menu or a person's details: "Block…", or "Unblock…" for somebody who is blocked. */
@Composable
fun blockLabel(person: String): String = localizedString(if (blockedHere(person)) "mobile.block_menu_unblock" else "mobile.block_menu")

/** Drawn once, by the app, over whichever page opened it. */
@Composable
fun BlockPersonHost(viewModel: BlockPersonViewModel) {
    val panel by viewModel.panel.collectAsState()
    panel?.let { BlockPersonSheet(it, onAct = viewModel::act, onClose = viewModel::close) }
}

/**
 * Block or unblock one person (CSD-152). The panel is the question: it says what a block stops and what it doesn't, and
 * its button does it. Afterwards it says what came of it, in the device's own words for it, until it is closed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockPersonSheet(panel: BlockPanel, onAct: () -> Unit, onClose: () -> Unit) {
    val t = CirisTheme.tokens
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.ground,
        contentColor = t.ink,
        dragHandle = null,
        modifier = Modifier.testable(BlockTags.SHEET),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp).navigationBarsPadding(),
        ) { BlockPersonCard(panel, onAct, onClose) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BlockPersonCard(panel: BlockPanel, onAct: () -> Unit, onClose: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val who = panel.name ?: localizedString("mobile.block_someone")
    val stage = panel.stage
    CardShell {
        Column(
            Modifier.fillMaxWidth().testable(BlockTags.STATE, blockState(panel)),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // A question until it is answered; then only whom it is about, over what came of it.
            val asks = stage == BlockStage.Explained || stage == BlockStage.Sending
            val title = if (!asks) panel.name else localizedString(if (panel.lifting) "mobile.block_title_unblock" else "mobile.block_title", "who", who)
            title?.let { Text(it, style = type.title, color = t.ink, modifier = Modifier.testable(BlockTags.TITLE, it)) }
            when (stage) {
                BlockStage.Explained, BlockStage.Sending -> if (panel.lifting) {
                    Line("mobile.block_unblock_means", BlockTags.WAY_BACK)
                } else {
                    Line("mobile.block_stops", BlockTags.STOPS)
                    Line("mobile.block_not_stopped", BlockTags.NOT_STOPPED)
                    if (panel.together.isNotEmpty()) Together("mobile.block_together", panel.together)
                    Line("mobile.block_seen", BlockTags.SEEN, t.dim)
                    Line("mobile.block_elsewhere", BlockTags.ELSEWHERE, t.dim)
                    Line("mobile.block_way_back", BlockTags.WAY_BACK, t.dim)
                }
                is BlockStage.Blocked -> {
                    Line("mobile.block_done", BlockTags.OUTCOME)
                    if (stage.leftChat) Line("mobile.block_left", BlockTags.LEFT)
                    if (stage.notLeft) {
                        val why = listOfNotNull(localizedString("mobile.block_not_left"), reasonSentence(stage.notLeftReason)).joinToString(" ")
                        Text(why, style = type.body, color = t.danger, modifier = Modifier.testable(BlockTags.NOT_LEFT, why))
                    }
                    if (stage.together.isNotEmpty()) Together("mobile.block_still_together", stage.together)
                    if (stage.invitationsLeft) Line("mobile.block_held", BlockTags.HELD)
                    Line("mobile.block_elsewhere", BlockTags.ELSEWHERE, t.dim)
                }
                BlockStage.Unblocked -> Line("mobile.block_undone", BlockTags.OUTCOME)
                is BlockStage.Refused -> {
                    val said = refusalSentence(stage.reasonId, null)
                    Text(said, style = type.body, color = t.danger, modifier = Modifier.testable(BlockTags.OUTCOME, said))
                }
                BlockStage.NotKnown -> Line("mobile.block_not_known", BlockTags.OUTCOME, t.danger)
            }
            val asking = stage == BlockStage.Explained || stage == BlockStage.Sending
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CirisTextButton(
                    localizedString(if (asking) "common_cancel" else "common_close"), tag = BlockTags.CLOSE,
                    onClick = onClose, enabled = stage != BlockStage.Sending,
                )
                if (asking && panel.lifting) CirisTextButton(
                    localizedString("mobile.block_unblock"), tag = BlockTags.UNBLOCK,
                    onClick = onAct, enabled = stage == BlockStage.Explained,
                )
                if (asking && !panel.lifting) CirisTextButton(
                    localizedString("network.peer_detail.confirm_block_button"), tag = BlockTags.BLOCK,
                    onClick = onAct, enabled = stage == BlockStage.Explained, danger = true,
                )
            }
            if (stage == BlockStage.Sending) {
                val why = localizedString("mobile.settings_saving")
                Text(why, style = type.label, color = t.dim, modifier = Modifier.testable("txt_block_person_saving", why))
            }
        }
    }
}

private fun blockState(panel: BlockPanel): String = when (panel.stage) {
    BlockStage.Explained -> "idle"
    BlockStage.Sending -> "loading"
    is BlockStage.Blocked, BlockStage.Unblocked -> "populated"
    is BlockStage.Refused -> "refused"
    BlockStage.NotKnown -> "error"
}

@Composable
private fun Line(key: String, tag: String, color: Color = CirisTheme.tokens.ink) {
    val said = localizedString(key)
    Text(said, style = CirisTheme.type.body, color = color, modifier = Modifier.testable(tag, said))
}

@Composable
private fun Together(key: String, groups: List<String>) {
    val said = localizedString(key, "groups", oneAfterTheOther(groups))
    Text(said, style = CirisTheme.type.body, color = CirisTheme.tokens.ink, modifier = Modifier.testable(BlockTags.TOGETHER, said))
}
