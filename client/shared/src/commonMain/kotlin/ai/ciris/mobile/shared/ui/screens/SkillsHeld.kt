package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.ImportedSkillData
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.ImportedSkillCard
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.viewmodels.AssistantSaid
import ai.ciris.mobile.shared.viewmodels.ImportedSkillsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * CSD-015 · Skills — what this agent already carries, and the paste door.
 *
 * The former Screen.SkillImport folded into Screen.SkillStudio: one card, the
 * Skills surface, with two doors to one act (`POST /import-skill`) — write a
 * skill here, or paste one somebody else wrote ([onPaste] opens the paste
 * door). This section is what the paste door used to hide: the list served by
 * `GET /v1/system/adapters/imported-skills`, each row removable behind a
 * ConfirmSheet (`DELETE …/imported-skills/{module}`).
 *
 * Tags: `card_skills_held` (the section), `state_skills_held_list` (its value
 * is the list's state, [heldListState]), `skills_held_loading`,
 * `skills_held_empty`, `skills_held_error` / `skills_held_not_on_this_node`
 * (never alike), `item_imported_skill_{module}`, `btn_delete_skill_{module}`,
 * `btn_skill_paste`. Under the list, [removeResult]: the last removal was
 * declined, or it isn't known whether it was done. A list that couldn't be
 * read says "Try refreshing": `btn_skills_held_refresh` ([onRefresh]) does.
 */
@Composable
fun SkillsHeldSection(
    state: ImportedSkillsState,
    removeResult: AssistantSaid?,
    onPaste: () -> Unit,
    onRemove: (ImportedSkillData) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth()
            .testable("card_skills_held")
            .testable("state_skills_held_list", heldListState(state)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            localizedString("mobile.skill_held_title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        when (state) {
            ImportedSkillsState.Idle -> Unit
            ImportedSkillsState.Loading ->
                StateBlock(ListState.Loading, tag = "skills_held_loading", inline = true)
            is ImportedSkillsState.Failed -> {
                ReadFailureBlock(state.failure, tagPrefix = "skills_held", refusedTag = "state_skills_held_list__refused", inline = true)
                if (state.failure is ReadFailure.Failed) {
                    CirisTextButton(localizedString("mobile.common_refresh"), tag = "btn_skills_held_refresh", onClick = onRefresh)
                }
            }
            is ImportedSkillsState.Loaded ->
                if (state.skills.isEmpty()) {
                    StateBlock(
                        ListState.Empty(localizedString("mobile.skill_held_empty")),
                        tag = "skills_held_empty",
                        inline = true,
                    )
                } else {
                    state.skills.forEach { skill ->
                        ImportedSkillCard(
                            skill = skill,
                            onDelete = { onRemove(skill) },
                            modifier = Modifier.testable("item_imported_skill_${skill.moduleName}"),
                        )
                    }
                }
        }
        when (removeResult) {
            is AssistantSaid.Declined ->
                SkillSaidLine(skillDeclinedText("mobile.skill_remove_declined", removeResult), tag = "txt_skills_remove_declined")
            AssistantSaid.Unknown -> SkillSaidLine(localizedString("mobile.data_act_no_answer"), tag = "txt_skills_remove_unknown")
            null -> Unit
        }
        OutlinedButton(
            onClick = onPaste,
            modifier = Modifier.fillMaxWidth().testableClickable("btn_skill_paste") { onPaste() },
        ) {
            Text(localizedString("mobile.skill_paste_door"))
        }
    }
}

/**
 * That an import or a removal was declined, with the reason where the bundle has a sentence for it. The AI assistant gives
 * most of its reasons as a sentence of its own with no id, in English: those are not drawn (CSD-015 section 3).
 */
@Composable
internal fun skillDeclinedText(textKey: String, said: AssistantSaid.Declined): String =
    listOfNotNull(localizedString(textKey), said.reasonKey?.let { localizedString(it) }).joinToString(" ")

/** What an import or a removal came to when it was not done, or when that isn't known, where it was asked for. */
@Composable
internal fun SkillSaidLine(text: String, tag: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.testable(tag, text),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(12.dp),
        )
    }
}

/**
 * A scan that gave no report: nobody answered, it broke, or the AI assistant can't read the text. What it says is wrong
 * with the text is drawn as it came, because nothing else says what to mend.
 */
@Composable
internal fun SkillScanFailed(failure: ReadFailure.Failed, tag: String) {
    StateBlock(
        ListState.Error(
            title = localizedString(failure.because ?: "mobile.skill_scan_failed"),
            body = when {
                failure.because != null -> null
                failure.detail != null -> localizedString("mobile.skill_scan_failed_body")
                else -> localizedString("mobile.that_failed_try_again")
            },
            detail = failure.detail,
        ),
        tag = tag,
        inline = true,
    )
}

/** Which state the held list is in (CSD-015). */
private fun heldListState(state: ImportedSkillsState): String = when (state) {
    ImportedSkillsState.Idle -> "idle"
    ImportedSkillsState.Loading -> "loading"
    is ImportedSkillsState.Failed -> state.failure.stateWord()
    is ImportedSkillsState.Loaded -> if (state.skills.isEmpty()) "empty" else "populated"
}

/**
 * The three facts of removing an imported skill (CSD-015; ConfirmSheet rule):
 * which skill, what changes (its tools leave the agent; the adapter directory
 * is deleted, so bringing it back means importing it again), and who acts (the
 * signed-in admin — the agent route is ADMIN-gated; the agent records no
 * signature for it).
 */
@Composable
fun skillRemovalFacts(skill: ImportedSkillData): List<ConfirmFact> = listOf(
    ConfirmFact(localizedString("mobile.skill_remove_fact_skill"), skill.moduleName, mono = true),
    ConfirmFact(localizedString("mobile.skill_remove_fact_effect"), localizedString("mobile.skill_remove_effect")),
    ConfirmFact(localizedString("mobile.skill_remove_fact_actor"), localizedString("mobile.skill_remove_actor")),
)

@Composable
fun SkillRemovalSheet(
    skill: ImportedSkillData,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmSheet(
        title = localizedString("mobile.skill_delete_confirm", mapOf("name" to skill.originalSkillName.ifBlank { skill.moduleName })),
        facts = skillRemovalFacts(skill),
        confirmLabel = localizedString("mobile.skill_delete_title"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        tagPrefix = "skill_remove",
    )
}
