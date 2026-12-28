package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.viewmodels.StopOutcome
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Whether the shell offers the stop (CSD-145 §2.1): not to an observer's session where an AI assistant runs, which the
 * assistant refuses. [role] is what this device says of the session; while that isn't known the control stays, and so
 * it does with no assistant, where the sheet says that nothing is running.
 */
internal fun stopOffered(hasAgent: Boolean, role: String?): Boolean = !hasAgent || !role.equals("OBSERVER", ignoreCase = true)

/**
 * STOP EVERYTHING — top right, every circle, every tab, above the scroll.
 *
 * On an agent build it names two facts (what is asked, what stays) and then
 * sends the emergency shutdown. The sheet STAYS OPEN after the press and draws
 * [outcome]: sent, then what the assistant's health says of it, or not sent. It
 * can be closed from the device's answer on. On a bare node nothing is thinking or
 * acting for the person, so the sheet says so — the button is still there, in
 * the same place, because it always is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopSheet(hasAgent: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit, outcome: StopOutcome? = null, onCheckAgain: () -> Unit = {}, device: String? = null) {
    if (hasAgent) {
        ConfirmSheet(
            title = localizedString("nav.stop.title"),
            facts = listOf(
                ConfirmFact(
                    localizedString("nav.stop.fact_ask_label"),
                    // The assistant of another device the app is connected to is named.
                    if (device == null) localizedString("nav.stop.fact_what_ask") else localizedString("mobile.stop_on_device", "name", device),
                ),
                ConfirmFact(
                    localizedString("nav.stop.fact_keeps_label"),
                    // On desktop the node runs in the assistant's process and goes offline with it (CSD-145 §2.1, 4).
                    localizedString(if (getPlatform() == Platform.DESKTOP && device == null) "nav.stop.fact_keeps_desktop" else "nav.stop.fact_keeps"),
                ),
            ),
            confirmLabel = localizedString("nav.stop.confirm"),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
            destructive = true,
            tagPrefix = "stop",
            allowTwoFacts = true,
            outcome = if (outcome == null) null else ({
                Column {
                    when (outcome) {
                        StopOutcome.SENDING ->
                            Text(localizedString("mobile.common_loading"), style = CirisTheme.type.body, color = CirisTheme.tokens.ink, modifier = Modifier.testable("state_stop_sending"))
                        // Until it is known, or some twenty seconds: it moves, and says that the stop was taken.
                        StopOutcome.SENT -> Column(Modifier.testable("state_stop_sent"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(localizedString("mobile.server_status_stopping"), style = CirisTheme.type.title, color = CirisTheme.tokens.ink)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(localizedString(stopOutcomeKey(outcome)), style = CirisTheme.type.body, color = CirisTheme.tokens.ink)
                        }
                        StopOutcome.UNCLEAR ->
                            Text(localizedString(stopOutcomeKey(outcome)), style = CirisTheme.type.body, color = CirisTheme.tokens.danger, modifier = Modifier.testable("state_stop_unclear"))
                        StopOutcome.STILL_ENDING ->
                            Text(localizedString(stopOutcomeKey(outcome)), style = CirisTheme.type.body, color = CirisTheme.tokens.ink, modifier = Modifier.testable("state_stop_still_ending"))
                        StopOutcome.STOPPED ->
                            Text(localizedString(stopOutcomeKey(outcome)), style = CirisTheme.type.body, color = CirisTheme.tokens.ink, modifier = Modifier.testable("state_stop_stopped"))
                        StopOutcome.STILL_RUNNING ->
                            Text(localizedString(stopOutcomeKey(outcome)), style = CirisTheme.type.body, color = CirisTheme.tokens.danger, modifier = Modifier.testable("state_stop_still_running"))
                        StopOutcome.NOT_CONFIRMED ->
                            Text(localizedString(stopOutcomeKey(outcome)), style = CirisTheme.type.body, color = CirisTheme.tokens.danger, modifier = Modifier.testable("state_stop_not_confirmed"))
                    }
                    if (outcome != StopOutcome.SENDING) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            if (outcome.mayLookAgain) {
                                CirisTextButton(localizedString("mobile.common_look_again"), tag = "btn_stop_check_again", onClick = onCheckAgain)
                            }
                            CirisTextButton(localizedString("common_close"), tag = "btn_stop_close", onClick = onDismiss)
                        }
                    }
                }
            }),
        )
        return
    }
    val t = CirisTheme.tokens
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.raised,
        contentColor = t.ink,
        shape = CirisShape.sheet,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(modifier = Modifier.fillMaxWidth().testable("sheet_stop").padding(18.dp).navigationBarsPadding()) {
            StateBlock(
                ListState.Empty(localizedString("nav.stop.nothing_body")),
                tag = "stop_nothing_running",
                inline = true,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CirisTextButton(localizedString("common_close"), tag = "btn_stop_nothing_close", onClick = onDismiss)
            }
        }
    }
}

/** The en key the sheet draws for a finished press. */
fun stopOutcomeKey(o: StopOutcome): String = when (o) {
    StopOutcome.SENDING, StopOutcome.SENT -> "nav.stop.sent"
    StopOutcome.STOPPED -> "nav.stop.stopped"
    StopOutcome.STILL_RUNNING -> "nav.stop.still_running"
    StopOutcome.STILL_ENDING -> "nav.stop.still_ending"
    StopOutcome.UNCLEAR -> "nav.stop.unclear"
    StopOutcome.NOT_CONFIRMED -> "nav.stop.not_confirmed"
}
