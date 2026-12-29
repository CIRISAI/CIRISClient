package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.WhereAreYou
import ai.ciris.mobile.shared.ui.components.reasonKey
import ai.ciris.mobile.shared.ui.primitives.ChoiceYesNo
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.viewmodels.AroundYouViewModel
import ai.ciris.mobile.shared.viewmodels.EnvironmentInfoViewModel
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent
import ai.ciris.mobile.shared.viewmodels.PlacePicked
import ai.ciris.mobile.shared.viewmodels.WhereYouAre
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.stateWord
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal object AroundTags {
    const val SEARCH = "input_environment_graph_search"
    const val COMMUNITIES = "opt_environment_graph_communities"
}

/** "Around you" (CSD-002): where you are, what is around you now, and the list of what is here. */
@Composable
internal fun AroundYouPage(
    around: AroundYouViewModel,
    items: EnvironmentInfoViewModel,
    hasAgent: Boolean,
    onNavigateBack: () -> Unit,
    onOpenTools: () -> Unit,
) {
    val state by items.state.collectAsState()
    LaunchedEffect(Unit) {
        items.setAgentAttached(hasAgent)
        items.startPolling()
    }
    // The probe of the AI assistant can answer after the page opened.
    LaunchedEffect(hasAgent) {
        items.setAgentAttached(hasAgent)
        around.open(hasAgent)
    }
    EnvironmentInfoScreen(
        state = state,
        onRefresh = items::refresh,
        onNavigateBack = onNavigateBack,
        onCategorySelected = items::setCategory,
        onAddItem = { items.showAddDialog(true) },
        onCreateItem = items::createItem,
        onDeleteItem = items::deleteItem,
        onDismissAddDialog = { items.showAddDialog(false) },
        onRemoveAsked = items::removeAsked,
        onOpenTools = onOpenTools,
        where = { WhereYouAreSection(around, onPlaceSaved = items::askNowAgain) },
    )
}

/** A section's heading, as large as the others'. */
@Composable
internal fun AroundHeading(text: String, tag: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp).testable(tag, text),
    )
}

/** One plain line of the page. */
@Composable
private fun Said(text: String, tag: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.testable(tag, text))

/** An answer that holds no place is `empty`. */
private fun placeState(read: LlmRead<*>, name: String?): String =
    if (read is LlmRead.Ok && name == null) "empty" else read.stateWord()

/** The place this device holds, in words, with Change; the question itself where none is held or it is being changed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhereYouAreSection(vm: AroundYouViewModel, onPlaceSaved: () -> Unit) {
    val s by vm.state.collectAsState()
    val communities by vm.communities.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AroundHeading(localizedString("mobile.setup_review_place"), "card_environment_graph_where")
        Card(
            modifier = Modifier.fillMaxWidth()
                .then(if (s.hasAgent) Modifier.testable("state_environment_graph_place_state", placeState(s.held, s.place)) else Modifier),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Place(s, vm)
                if (s.asking) Question(s, vm, onPlaceSaved)
                if (s.saving) Text(localizedString("mobile.settings_saving"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Outcome(s.picked)
                Said(
                    localizedString(if (s.hasAgent) "mobile.setup_private_place_detail" else "mobile.setup_private_place_detail_here"),
                    "txt_environment_graph_place_note",
                )
            }
        }
        ChoiceYesNo(
            tag = AroundTags.COMMUNITIES,
            question = localizedString("mobile.setup_private_location"),
            value = when (communities) {
                LocalCommunityIntent.YES -> true
                LocalCommunityIntent.NO -> false
                LocalCommunityIntent.UNANSWERED -> null
            },
            onChange = vm::answerCommunities,
            detail = localizedString("mobile.setup_place_kept_here"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Place(s: WhereYouAre, vm: AroundYouViewModel) {
    when (val read = s.held) {
        LlmRead.Idle -> Unit
        LlmRead.Loading -> if (s.hasAgent) Said(localizedString("mobile.state_loading"), "state_environment_graph_place_state__loading")
        is LlmRead.Failed -> StateBlock(
            state = ListState.Error(title = localizedString("mobile.settings_place_unread"), body = read.failure.reasonKey()?.let { localizedString(it) }),
            tag = if (s.hasAgent) "state_environment_graph_place_state__error" else "txt_environment_graph_place_here_unread",
            inline = true,
            action = {
                val retry = if (s.hasAgent) "btn_environment_graph_place_retry" else "btn_environment_graph_place_here_retry"
                TextButton(onClick = vm::read, modifier = Modifier.testableWithHandler(retry) { vm.read() }) {
                    Text(localizedString("mobile.common_retry"))
                }
            },
        )
        is LlmRead.Ok -> {
            val name = read.answer()?.name
            if (name == null) {
                if (s.hasAgent) Said(localizedString("mobile.settings_not_set"), "state_environment_graph_place_state__empty")
                return
            }
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testable("txt_environment_graph_place", name),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.changing) {
                    CirisTextButton(localizedString("mobile.common_cancel"), tag = "btn_environment_graph_keep_as_is", onClick = vm::keepAsIs)
                } else {
                    CirisTextButton(localizedString("mobile.around_change"), tag = "btn_environment_graph_change_place", onClick = vm::change, enabled = !s.saving)
                    // With an AI assistant nothing takes the place away yet (CIRISAgent#1525).
                    if (!s.hasAgent) CirisTextButton(localizedString("mobile.common_remove"), tag = "btn_environment_graph_remove_place", onClick = vm::remove)
                }
            }
        }
    }
}

@Composable
private fun Question(s: WhereYouAre, vm: AroundYouViewModel, onPlaceSaved: () -> Unit) {
    val query by vm.finder.query.collectAsState()
    WhereAreYou(
        tag = AroundTags.SEARCH,
        value = if (s.hasAgent) query else s.typed,
        onValueChange = vm::type,
        finder = vm.finder.takeIf { s.hasAgent },
        onPick = { vm.pick(it, onPlaceSaved) },
        foundTag = { at -> "btn_environment_graph_pick_place.$at" },
        searchLine = { read, line ->
            val state = if (read.answer()?.isEmpty() == true) "empty" else read.stateWord()
            Modifier.testable("state_environment_graph_places_state", state).then(
                when (state) {
                    "loading" -> Modifier.testable("state_environment_graph_places_state__loading", line)
                    "error" -> Modifier.testable("state_environment_graph_places_state__error", line)
                    "empty" -> Modifier.testable("state_environment_graph_places_state__empty", line)
                    else -> Modifier
                }
            )
        },
        enabled = !s.saving,
    )
    if (s.hasAgent) return
    val ready = s.typed.isNotBlank()
    if (!ready) Said(localizedString("mobile.around_place_reason"), "btn_environment_graph_save_place__reason")
    CirisButton(localizedString("mobile.common_save"), tag = "btn_environment_graph_save_place", onClick = vm::save, enabled = ready)
}

@Composable
private fun Outcome(picked: PlacePicked?) {
    when (picked) {
        null -> Unit
        PlacePicked.Saved -> Said(localizedString("mobile.around_place_moved"), "txt_environment_graph_place_moved")
        is PlacePicked.Not -> {
            val error = MaterialTheme.colorScheme.error
            val where = mapOf("place" to picked.pick.place)
            if (picked.pick.known) Said(localizedString("mobile.settings_place_not_saved", where), "txt_environment_graph_place_not_saved", error)
            else Said(localizedString("mobile.settings_place_unknown", where), "txt_environment_graph_place_unknown", error)
        }
    }
}
