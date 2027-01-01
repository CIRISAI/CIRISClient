package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.viewmodels.ActRefusal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * START OVER, OR ERASE EVERYTHING (CSD-039 section 1.1, CIRISClient#643).
 *
 * The owner's ruling (2026-12-22): there are two options and both are presented, named so that neither can be taken for
 * the other. This file is the one place that draws them on the Data page: one section, both choices, side by side where
 * there is room and stacked where there is not, and one confirm each. The code and the node's routes call them reset
 * (`btn_reset_account`, `POST /v1/system/data/reset-account`) and wipe (`btn_wipe_signing_key`, `.../wipe-signing-key`);
 * a person never reads either word.
 */

/** Two cards fit side by side from here; below it they are stacked, Start over first. */
internal val START_OVER_SIDE_BY_SIDE = 560.dp

@Composable
internal fun StartOverOrEraseSection(
    /** What stays behind, as bundle keys ([ResetSaid.note]), said beside each name and not only in the confirm. */
    startOverStays: List<String>,
    eraseStays: List<String>,
    isStartingOver: Boolean,
    isErasing: Boolean,
    /** An earlier act got no answer and its re-read has not shown it did not happen. */
    locked: Boolean,
    unknownAct: ai.ciris.mobile.shared.viewmodels.UnknownAct?,
    onReread: () -> Unit,
    refusal: ActRefusal?,
    onStartOver: () -> Unit,
    onErase: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = localizedString("mobile.data_over_section"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        val helper = localizedString("mobile.data_over_helper")
        Text(helper, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testable("txt_data_over_helper", helper))

        unknownAct?.let { UnknownActBlock(it, onReread) }
        refusal?.let { ActRefusedBlock(it) }

        val startOver: @Composable (Modifier) -> Unit = { m ->
            OverCard(
                name = "mobile.data_start_over",
                desc = "mobile.data_start_over_desc",
                stays = startOverStays,
                staysTag = "txt_data_start_over_stays",
                working = isStartingOver,
                workingKey = "mobile.data_starting_over",
                enabled = !isStartingOver && !isErasing && !locked,
                buttonTag = "btn_reset_account",
                container = MaterialTheme.colorScheme.tertiaryContainer,
                ink = MaterialTheme.colorScheme.onTertiaryContainer,
                button = MaterialTheme.colorScheme.tertiary,
                onButton = MaterialTheme.colorScheme.onTertiary,
                onClick = onStartOver,
                modifier = m,
            )
        }
        val erase: @Composable (Modifier) -> Unit = { m ->
            OverCard(
                name = "mobile.data_erase_all",
                desc = "mobile.data_erase_all_desc",
                stays = eraseStays,
                staysTag = "txt_data_erase_all_stays",
                working = isErasing,
                workingKey = "mobile.data_erasing_all",
                enabled = !isStartingOver && !isErasing && !locked,
                buttonTag = "btn_wipe_signing_key",
                container = MaterialTheme.colorScheme.errorContainer,
                ink = MaterialTheme.colorScheme.onErrorContainer,
                button = MaterialTheme.colorScheme.error,
                onButton = MaterialTheme.colorScheme.onError,
                onClick = onErase,
                modifier = m,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= START_OVER_SIDE_BY_SIDE) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    startOver(Modifier.weight(1f))
                    erase(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    startOver(Modifier.fillMaxWidth())
                    erase(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun OverCard(
    name: String,
    desc: String,
    stays: List<String>,
    staysTag: String,
    working: Boolean,
    workingKey: String,
    enabled: Boolean,
    buttonTag: String,
    container: Color,
    ink: Color,
    button: Color,
    onButton: Color,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = container)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(localizedString(name), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ink)
            // What stays is said right under the name: "everything" is a promise.
            if (stays.isNotEmpty()) {
                val said = joined(stays)
                Text(
                    said,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    modifier = Modifier.testable(staysTag, said),
                )
            }
            Text(localizedString(desc), style = MaterialTheme.typography.bodySmall, color = ink)
            Text(localizedString("mobile.data_other_apps_kept"), style = MaterialTheme.typography.bodySmall, color = ink)
            val label = localizedString(if (working) workingKey else name)
            Button(
                onClick = onClick,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = button, contentColor = onButton),
                modifier = Modifier.fillMaxWidth().testableClickable(buttonTag, text = label, enabled = enabled) { onClick() },
            ) {
                if (working) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = onButton, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(label)
            }
        }
    }
}

internal const val CLOSES = "mobile.data_closes_iphone"

/** What both acts mean for whose device it is: said before the press, at every door. */
internal const val NO_OWNER_AFTER = "mobile.data_no_owner_after"

/**
 * Whether the app goes with the act, said before the press. On an iPhone this device's CIRIS runs in the app and ends its process
 * after the answer, and nothing opens it again. Android's app opens itself again (`AppRestarter`), a computer's does not close.
 */
internal fun closesAfterwards(on: ai.ciris.mobile.shared.platform.Platform = ai.ciris.mobile.shared.platform.getPlatform()): Boolean =
    on == ai.ciris.mobile.shared.platform.Platform.IOS

/** Start over: whose data, what goes, what stays and what comes next, and the owner's part in it. */
@Composable
internal fun StartOverConfirm(
    said: ResetSaid,
    endsOwnership: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    readHalted: suspend () -> Boolean = { false },
    closes: Boolean = closesAfterwards(),
) {
    val halted by produceState(false) { value = readHalted() }
    ConfirmSheet(
        title = localizedString("mobile.data_start_over_confirm"),
        facts = overFacts(
            who = "mobile.data_start_over_fact_who",
            changes = listOfNotNull("mobile.data_start_over_desc", said.removed, CLOSES.takeIf { closes }, "mobile.data_other_apps_kept"),
            owner = ownerFact(wipe = false, endsOwnership = endsOwnership),
        ),
        note = noteWithHalt(said.note, halted),
        confirmLabel = localizedString("mobile.data_start_over"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        tagPrefix = "reset",
    )
}

/** Erase everything: the same, with the key among what goes. */
@Composable
internal fun EraseEverythingConfirm(
    said: ResetSaid,
    endsOwnership: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    readHalted: suspend () -> Boolean = { false },
    closes: Boolean = closesAfterwards(),
) {
    val halted by produceState(false) { value = readHalted() }
    ConfirmSheet(
        title = localizedString("mobile.data_erase_all_confirm"),
        facts = overFacts(
            who = "mobile.data_erase_all_fact_who",
            changes = listOfNotNull("mobile.data_erase_all_desc", said.removed, "mobile.data_erase_all_next", CLOSES.takeIf { closes }, "mobile.data_other_apps_kept"),
            owner = ownerFact(wipe = true, endsOwnership = endsOwnership),
        ),
        note = noteWithHalt(said.note, halted),
        confirmLabel = localizedString("mobile.data_erase_all"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        tagPrefix = "wipe_key",
    )
}

/** What stays, and with a halt in force on this device that sentence too: its records are kept through both acts. */
@Composable
private fun noteWithHalt(stays: List<String>, halted: Boolean): String? =
    listOfNotNull(joined(stays).ifEmpty { null }, if (halted) localizedString("mobile.constitutional_halt_active") else null)
        .joinToString("\n\n").ifEmpty { null }

@Composable
private fun joined(keys: List<String>): String = keys.map { localizedString(it) }.joinToString(" ")

@Composable
private fun overFacts(who: String, changes: List<String>, owner: Pair<String, List<String>>): List<ConfirmFact> = listOf(
    ConfirmFact(localizedString("mobile.data_fact_who"), localizedString(who)),
    ConfirmFact(localizedString("mobile.data_fact_changes"), joined(changes)),
    ConfirmFact(localizedString(owner.first), joined(owner.second)),
)

/**
 * The confirm's third fact, label and lines. A node that lists `node:reset-ends-ownership` signs the end of the
 * ownership before it clears anything, on both acts, so the fact says that. A node that does not signs nothing, and
 * the fact says that. Decided by the feature, never by a version.
 */
internal fun ownerFact(wipe: Boolean, endsOwnership: Boolean): Pair<String, List<String>> =
    if (!endsOwnership) {
        "mobile.data_fact_authorised" to listOf("mobile.data_fact_owner_session")
    } else {
        "mobile.data_fact_ownership" to listOf(
            if (wipe) "mobile.data_erase_all_ends_ownership" else "mobile.data_start_over_ends_ownership",
            NO_OWNER_AFTER,
            "mobile.data_no_undo",
        )
    }

/** The node said no: nothing was erased and nothing restarts. Its reason in the person's words when the bundle has it. */
@Composable
private fun ActRefusedBlock(refusal: ActRefusal) {
    val id = refusal.reasonId
    val worded = id?.let { r -> localizedString(r).takeIf { it != r && it.isNotBlank() } }
    StateBlock(
        ListState.Error(title = localizedString("mobile.data_act_refused"), body = worded, detail = id ?: refusal.detail),
        tag = "txt_data_act_refused",
        inline = true,
    )
}

/**
 * An act that got no answer: "No answer: it isn't known whether this was done", then what the
 * re-read says (or that it is reading, or could not tell). The acts stay locked until a read
 * has shown it did NOT happen.
 */
@Composable
private fun UnknownActBlock(act: ai.ciris.mobile.shared.viewmodels.UnknownAct, onReread: () -> Unit) {
    val kind = ai.ciris.mobile.shared.viewmodels.UnknownActKind.WIPE_KEY == act.kind
    val key = when (act.read) {
        ai.ciris.mobile.shared.viewmodels.UnknownActRead.READING -> "mobile.data_act_reading"
        ai.ciris.mobile.shared.viewmodels.UnknownActRead.HAPPENED -> if (kind) "mobile.data_erase_all_reread_happened" else "mobile.data_start_over_reread_happened"
        ai.ciris.mobile.shared.viewmodels.UnknownActRead.NOT_HAPPENED -> if (kind) "mobile.data_erase_all_reread_not" else "mobile.data_start_over_reread_not"
        ai.ciris.mobile.shared.viewmodels.UnknownActRead.UNREADABLE -> if (kind) "mobile.data_erase_all_reread_unreadable" else "mobile.data_start_over_reread_unreadable"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().testable("txt_data_act_no_answer")) {
        StateBlock(
            ListState.Error(title = localizedString("mobile.data_act_no_answer"), body = null, detail = null),
            tag = "txt_data_act_no_answer_title",
            inline = true,
        )
        Text(
            text = localizedString(key),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testable("txt_data_act_reread_result"),
        )
        if (act.read == ai.ciris.mobile.shared.viewmodels.UnknownActRead.UNREADABLE) {
            TextButton(
                onClick = onReread,
                modifier = Modifier.testableClickable("btn_data_act_reread") { onReread() },
            ) { Text(localizedString("mobile.data_act_reread_button")) }
        }
    }
}

/**
 * What a Reset or Wipe confirm says of what goes (CSD-039). Keys, not words.
 *
 * With `node:reset-clears-assistant-files` the node removes everything, file by file past one in use, and finishes at
 * its next start what it could not: node-only adds nothing, and with an AI assistant [removed] says in a person's
 * words what goes (chats, memories, settings, the AI provider key and its choices, the logs, older archived data) and
 * [note] that imported skills stay, which no reset removes. Without the word the node may leave the data (on Windows a file in use kept all
 * of it), so [note] says this version may not remove it (on a Windows desktop: will not, until CIRIS is updated) and
 * that the app checks afterwards; with an AI assistant, that its provider key and the logs stay; and on Wipe, that the
 * key goes even where the data stays. Removal is never promised without the word.
 */
internal data class ResetSaid(val removed: String? = null, val note: List<String> = emptyList())

internal fun resetSaid(hasAgent: Boolean, clears: Boolean, windows: Boolean, wipe: Boolean, remote: Boolean = false): ResetSaid =
    if (clears) {
        ResetSaid(
            // A CIRIS someone else runs takes its AI provider key from its container's environment, which no reset
            // removes: there the key is never promised to go.
            removed = if (!hasAgent) null else if (remote) "mobile.data_assistant_files_removed_remote" else "mobile.data_assistant_files_removed",
            note = if (!hasAgent) emptyList() else listOfNotNull(
                if (remote) "mobile.data_provider_key_remote" else null,
                "mobile.data_imported_skills_stay",
            ),
        )
    } else {
        ResetSaid(
            note = listOfNotNull(
                // "Will not" is this machine's Windows; a CIRIS elsewhere may run on anything.
                if (windows && !remote) "mobile.data_reset_will_not_remove" else "mobile.data_reset_may_not_remove",
                if (hasAgent) (if (remote) "mobile.data_provider_key_remote" else "mobile.data_assistant_files_stay") else null,
                if (hasAgent) "mobile.data_imported_skills_stay" else null,
                if (wipe) "mobile.data_wipe_key_goes_anyway" else null,
            ),
        )
    }

