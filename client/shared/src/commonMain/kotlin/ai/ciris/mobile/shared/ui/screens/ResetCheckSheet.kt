package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
        title = { Text(localizedString(if (wipe) "mobile.data_check_title_wipe" else "mobile.data_check_title_reset")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val verdict = localizedString(keys.first())
                Text(verdict, color = if (result.notDone) t.danger else t.ink, modifier = Modifier.testable("txt_reset_check_verdict", verdict))
                keys.getOrNull(1)?.let { k ->
                    val why = localizedString(k)
                    Text(why, color = if (result.notDone) t.danger else t.ink, modifier = Modifier.testable("txt_reset_check_why", why))
                }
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
            listOf(if (wipe) "mobile.data_check_done_wipe" else "mobile.data_check_done_reset")
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.STILL_SET_UP ->
            listOf(if (wipe) "mobile.data_check_not_done_wipe" else "mobile.data_check_not_done_reset", "mobile.data_check_still_set_up")
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.OLD_SESSION_WORKS ->
            listOf(if (wipe) "mobile.data_check_not_done_wipe" else "mobile.data_check_not_done_reset", "mobile.data_check_old_session")
        ai.ciris.mobile.shared.viewmodels.ResetCheckOutcome.NOT_KNOWN -> listOf("mobile.data_check_not_known")
    }
}
