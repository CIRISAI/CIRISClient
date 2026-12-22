package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp


/**
 * A reset or wipe's answer, said before the restart (CSD-039): it finishes when CIRIS restarts (never "done"), these
 * stayed, or it did not complete (nothing restarts). The paths are the node's `not_removed`; its message is a detail line.
 */
@Composable
internal fun ActOutcomeSheet(left: ai.ciris.mobile.shared.viewmodels.ActOutcome, onContinue: () -> Unit) {
    val wipe = left.kind == ai.ciris.mobile.shared.viewmodels.UnknownActKind.WIPE_KEY
    val state = left.state
    val title = when (state) {
        ai.ciris.mobile.shared.viewmodels.ActOutcomeState.FINISHES_ON_RESTART -> "mobile.data_leftover_finishes_title"
        ai.ciris.mobile.shared.viewmodels.ActOutcomeState.STAYED ->
            // The data was erased and something was left on purpose: said as that, never "everything" and never a failure.
            if (left.paths.isEmpty()) "mobile.data_over_erased_title" else "mobile.data_leftover_title"
        ai.ciris.mobile.shared.viewmodels.ActOutcomeState.NOT_COMPLETE ->
            if (wipe) "mobile.data_erase_all_not_complete" else "mobile.data_start_over_not_complete"
    }
    val pathsLabel = if (state == ai.ciris.mobile.shared.viewmodels.ActOutcomeState.STAYED) {
        "mobile.data_leftover_paths_label"
    } else {
        "mobile.data_leftover_still_label"
    }
    val button = if (state == ai.ciris.mobile.shared.viewmodels.ActOutcomeState.NOT_COMPLETE) "mobile.common_ok" else "mobile.data_leftover_continue"
    val places = placesSaid(left.places)
    val attention = places.filter { it.attention }.map { placeWords(it) }.distinct()
    val others = places.filterNot { it.attention }.map { placeWords(it) }.distinct() + left.paths
    ConfirmSheet(
        title = localizedString(title),
        facts = listOfNotNull(
            // A key, a secret or a conversation may remain: first, and marked.
            if (attention.isEmpty()) null else ConfirmFact(localizedString("mobile.data_over_attention_label"), attention.joinToString("\n")),
            if (others.isEmpty() && attention.isNotEmpty()) null else ConfirmFact(localizedString(pathsLabel), others.joinToString("\n").ifBlank { "—" }),
            ConfirmFact(localizedString("mobile.data_leftover_detail_label"), left.detail.ifBlank { "—" }),
        ),
        allowTwoFacts = true,
        note = if (left.ownershipKept) localizedString(ai.ciris.mobile.shared.viewmodels.OWNERSHIP_NOT_ENDED) else null,
        confirmLabel = localizedString(button),
        onConfirm = onContinue,
        onDismiss = onContinue,
        tagPrefix = "data_act_leftover",
        outcome = {
            ai.ciris.mobile.shared.ui.primitives.CirisButton(
                localizedString(button),
                tag = "btn_data_act_leftover_continue",
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

/**
 * What the node answered after the restart (CSD-039, [ai.ciris.mobile.shared.viewmodels.ResetCheck]): done only when
 * it is a first run and the old session is refused; otherwise, in the danger colour, that the data on this device was
 * not removed and what to do. Drawn over whatever screen the start opened.
 */
@Composable
fun ResetCheckSheet(result: ai.ciris.mobile.shared.viewmodels.ResetCheckResult, onClose: () -> Unit) {
    val wipe = result.kind == ai.ciris.mobile.shared.viewmodels.UnknownActKind.WIPE_KEY
    val keys = resetCheckWords(result)
    val t = CirisTheme.tokens
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(localizedString(if (wipe) "mobile.data_erase_all_check_title" else "mobile.data_start_over_check_title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val verdict = localizedString(keys.first())
                Text(verdict, color = if (result.notDone) t.danger else t.ink, modifier = Modifier.testable("txt_reset_check_verdict", verdict))
                keys.getOrNull(1)?.let { k ->
                    val why = localizedString(k)
                    Text(why, color = if (result.notDone) t.danger else t.ink, modifier = Modifier.testable("txt_reset_check_why", why))
                }
                // What the answer said stayed: a key, a secret or a conversation first, in the danger colour.
                val places = placesSaid(result.places)
                if (places.isNotEmpty()) {
                    val urgent = places.filter { it.attention }.map { placeWords(it) }.distinct()
                    if (urgent.isNotEmpty()) {
                        val said = localizedString("mobile.data_over_attention_label") + ": " + urgent.joinToString(" ")
                        Text(said, color = t.danger, modifier = Modifier.testable("txt_reset_check_attention", said))
                    }
                    val rest = places.filterNot { it.attention }.map { placeWords(it) }.distinct()
                    if (rest.isNotEmpty()) {
                        val said = rest.joinToString(" ")
                        Text(said, color = t.ink, modifier = Modifier.testable("txt_reset_check_stayed", said))
                    }
                }
                // The act's answer's own sentence (0.7.6), as it came: a detail, never the verdict.
                result.detail?.let { d -> Text(d, color = t.dim, modifier = Modifier.testable("txt_reset_check_detail", d)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose, modifier = Modifier.testableClickable("btn_reset_check_ok") { onClose() }) {
                Text(localizedString("mobile.common_ok"))
            }
        },
        modifier = Modifier.testable(if (result.notDone) "sheet_reset_check_not_done" else "sheet_reset_check"),
    )
}

/** The lines [ResetCheckSheet] draws, in order: the verdict, then why when it is not done. */
internal fun resetCheckWords(result: ai.ciris.mobile.shared.viewmodels.ResetCheckResult): List<String> {
    val wipe = result.kind == ai.ciris.mobile.shared.viewmodels.UnknownActKind.WIPE_KEY
    return when (result.outcome) {
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.DONE ->
            listOf(if (wipe) "mobile.data_erase_all_check_done" else "mobile.data_start_over_check_done")
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.STILL_SET_UP ->
            listOf(if (wipe) "mobile.data_erase_all_check_not_done" else "mobile.data_start_over_check_not_done", "mobile.data_check_still_set_up")
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.OLD_SESSION_WORKS ->
            listOf(if (wipe) "mobile.data_erase_all_check_not_done" else "mobile.data_start_over_check_not_done", "mobile.data_check_old_session")
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.NOT_KNOWN -> listOf("mobile.data_check_not_known")
    }
}

/** One place that stayed: the bundle key asked for, and whether a key, a secret or a conversation may be in it. */
internal data class PlaceSaid(val key: String, val attention: Boolean)

/** The places in which a key, a secret or a conversation may remain (CIRISServer 0.7.7). */
private val ATTENTION_PLACES =
    setOf("assistant_signing_secret", "assistant_keys", "assistant_folder_not_checked", "assistant_debug_recording")

/** `data.not_removed_places` as `mobile.data_left_<id>`, the ones that need attention first (CSD-039 section 1.1). None is dropped. */
internal fun placesSaid(ids: List<String>): List<PlaceSaid> =
    ids.map { PlaceSaid("mobile.data_left_$it", attention = it in ATTENTION_PLACES) }.sortedByDescending { it.attention }

/** The place's sentence. An id the bundle has no words for is "something else", never shown raw. */
@Composable
private fun placeWords(place: PlaceSaid): String =
    localizedString(place.key).takeIf { it != place.key && it.isNotBlank() } ?: localizedString("mobile.data_over_place_other")
