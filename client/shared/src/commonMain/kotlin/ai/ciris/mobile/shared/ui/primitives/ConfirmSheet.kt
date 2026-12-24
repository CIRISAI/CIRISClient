package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE 8 · ConfirmSheet — three facts, two buttons. Sharing out, and
 * every other outward act.
 *
 * "Sharing outward always confirms; pulling inward never does. The confirm
 * names three facts about what changes — never a generic 'are you sure'."
 * Exactly three, and THE TESTS HOLD IT, NOT THE PERSON'S PRESS: `ConfirmFactsCountTest`
 * reads every caller and fails on a list it cannot prove is three. This used to
 * throw here; a confirm with two facts then closed the app on a phone and drew
 * nothing on a desktop. At run time the sheet draws what it was given, logs the
 * mistake, and still asks: a confirm is never skipped.
 */
@Immutable
data class ConfirmFact(val label: String, val value: String, val mono: Boolean = false)

/** What is wrong with the number of [facts], for the log; null when nothing is. Never thrown. */
fun confirmFactsFault(facts: List<ConfirmFact>, allowTwo: Boolean = false): String? =
    if (facts.size == 3 || (allowTwo && facts.size == 2)) null else "a confirm names exactly three facts, got ${facts.size}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmSheet(
    title: String,
    facts: List<ConfirmFact>,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = localizedString("mobile.confirm_cancel"),
    destructive: Boolean = false,
    tagPrefix: String = "confirm",
    /**
     * A limit the person must know before confirming, when there is one — what
     * this confirm CANNOT show them (e.g. a check the node does not offer yet).
     * Not a fourth fact: the three facts say what changes; this says what is
     * not known. Tagged `<tagPrefix>_note`.
     */
    note: String? = null,
    /** The stop sheet and the answer to a start over or an erase may have two facts to name; every confirm keeps three. */
    allowTwoFacts: Boolean = false,
    /**
     * Drawn in place of the confirm/cancel row when non-null: the answer to
     * the press, so the sheet can stay open and say what happened.
     */
    outcome: (@Composable () -> Unit)? = null,
) {
    val fault = confirmFactsFault(facts, allowTwoFacts)
    // With `+`: packaging/check_csd5.py takes a literal that holds the prefix for one of the sheet's tags.
    LaunchedEffect(title, fault) { if (fault != null) PlatformLogger.e("ConfirmSheet", "$fault: sheet_" + tagPrefix) }
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.raised,
        contentColor = t.ink,
        shape = CirisShape.sheet,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        // THE BUTTONS ARE PINNED, THE FACTS SCROLL. With no scroll at all, a
        // confirm taller than a small phone squeezed its third fact and its
        // note to nothing: the buttons stayed, the facts the person is meant to
        // read before confirming did not, and nothing could bring them back.
        // Same shape as the receipt's hidden Close (matrix run 36752849889).
        Column(
            modifier = Modifier.fillMaxWidth().testable("sheet_$tagPrefix", title)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp).navigationBarsPadding(),
        ) {
            Text(title, style = type.title, color = t.ink)
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .testableVerticalScroll(name = "sheet_$tagPrefix"),
            ) {
                facts.forEachIndexed { i, f ->
                    FieldRow(label = f.label, value = f.value, mono = f.mono, tag = "${tagPrefix}_fact_${i + 1}", divider = i < facts.size - 1)
                }
                if (note != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(note, style = type.body, color = t.danger, modifier = Modifier.testable("${tagPrefix}_note", note))
                }
            }
            Spacer(Modifier.height(16.dp))
            if (outcome != null) {
                outcome()
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, alignment = androidx.compose.ui.Alignment.End)) {
                    CirisTextButton(dismissLabel, tag = "btn_${tagPrefix}_cancel", onClick = onDismiss)
                    CirisButton(confirmLabel, tag = "btn_${tagPrefix}_confirm", onClick = onConfirm, danger = destructive)
                }
            }
        }
    }
}
