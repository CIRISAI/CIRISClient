package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.ceg.unnamedPersonTitle
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.BlockedPerson
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.rowsThatShowTheirKey
import ai.ciris.mobile.shared.ui.screens.stateWord
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.BlockedList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Tags of the list of the blocked (CSD-152 section 2.2). */
object BlockedPeopleTags {
    const val CARD = "card_blocked_people"
    /** Its text is the state's name. */
    const val STATE = "state_block_person_list"
    const val ELSEWHERE = "txt_blocked_people_elsewhere"
    const val REFRESH = "btn_blocked_people_refresh"
    fun row(key: String) = "row_blocked_person.$key"
    fun unblock(key: String) = "btn_blocked_person_unblock.$key"
}

/**
 * Everybody this device refuses, with Unblock on each: the first thing on Me, Privacy (CSD-152 section 2.2). Nothing at
 * all where the device blocks nobody for real, or has no such list.
 */
@Composable
fun BlockedPeopleCard() {
    val vm = blockingOffered() ?: return
    LaunchedEffect(vm) { vm.openList() }
    val list by vm.everybody.collectAsState()
    if (list == BlockedList.NotAsked || list == BlockedList.NotServed) return
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(tag = BlockedPeopleTags.CARD) {
        Column(Modifier.fillMaxWidth().testable(BlockedPeopleTags.STATE, listWord(list)), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(localizedString("mobile.blocked_people_title"), style = type.title, color = t.ink)
            when (val l = list) {
                BlockedList.NotAsked, BlockedList.NotServed -> Unit
                BlockedList.Loading -> StateBlock(ListState.Loading, tag = "state_block_person_list__loading", inline = true)
                is BlockedList.Failed -> {
                    val because = (l.failure as? ReadFailure.Refused)?.textKey ?: "mobile.state_read_failed_body"
                    StateBlock(
                        ListState.Error(localizedString("mobile.state_read_failed"), localizedString(because)),
                        tag = if (l.failure is ReadFailure.Refused) "state_block_person_list__refused" else "state_block_person_list__error", inline = true,
                    )
                }
                is BlockedList.Loaded -> if (l.people.isEmpty()) {
                    StateBlock(ListState.Empty(localizedString("mobile.blocked_people_none"), glyph = GlyphName.INFO), tag = "state_block_person_list__empty", inline = true)
                } else {
                    val names = l.people.map { it.calledHere() }
                    val keyed = rowsThatShowTheirKey(names)
                    l.people.forEachIndexed { i, p -> BlockedRow(p, names[i], keyShown = i in keyed) { vm.ask(p.keyId, names[i], lifting = true) } }
                    val elsewhere = localizedString("mobile.block_elsewhere")
                    Text(elsewhere, style = type.body, color = t.dim, modifier = Modifier.testable(BlockedPeopleTags.ELSEWHERE, elsewhere))
                }
            }
            CirisTextButton(localizedString("mobile.common_refresh"), tag = BlockedPeopleTags.REFRESH, onClick = { vm.openList() }, enabled = list != BlockedList.Loading)
        }
    }
}

/** This person's own name for them, else the name they gave themselves; null where there is neither. */
private fun BlockedPerson.calledHere(): String? = PersonNames.known(keyId) ?: displayName?.takeIf { it.isNotBlank() }

@Composable
private fun BlockedRow(person: BlockedPerson, name: String?, keyShown: Boolean, onUnblock: () -> Unit) = ItemRow(
    glyph = GlyphName.PERSON,
    title = name ?: unnamedPersonTitle(),
    meta = if (keyShown) shortKey(person.keyId, head = 16, tail = 0) else null,
    secondary = person.sinceWhen()?.let { localizedString("mobile.blocked_people_since", "date", formatDate(it)) },
    tag = BlockedPeopleTags.row(person.keyId),
    controls = { CirisTextButton(localizedString("mobile.block_menu_unblock"), tag = BlockedPeopleTags.unblock(person.keyId), onClick = onUnblock) },
    onClick = null,
)

private fun listWord(list: BlockedList): String = when (list) {
    BlockedList.NotAsked -> "idle"
    BlockedList.NotServed -> "not_on_this_node"
    BlockedList.Loading -> "loading"
    is BlockedList.Failed -> list.failure.stateWord()
    is BlockedList.Loaded -> if (list.people.isEmpty()) "empty" else "populated"
}
