package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.ui.primitives.SchoolBand
import ai.ciris.mobile.shared.ui.primitives.StepFlow
import ai.ciris.mobile.shared.ui.shell.DirectConnect
import ai.ciris.mobile.shared.ui.shell.DirectConnectAnswers
import ai.ciris.mobile.shared.ui.shell.DirectConnectResult
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** How long setup waits for the node to say whether to put the question. No answer: setup goes on, and the owner has the switch. */
internal const val ROUTER_ASK_WAIT_MS = 6_000L

/** How long an answer may take to store before setup offers to go on without waiting for it. */
internal const val ROUTER_SAVE_WAIT_MS = 5_000L

/** Whether the node says to put the question, asked for at most [ROUTER_ASK_WAIT_MS]. A node that does not answer is a no. */
internal suspend fun routerQuestionDue(held: DirectConnect): Boolean {
    withTimeoutOrNull(ROUTER_ASK_WAIT_MS) {
        val pace = PollPace()
        while (!held.load()) pace.pause(1_000)
    }
    return held.asks
}

/**
 * The last thing setup asks (CSD-150), after Apply and before the app opens: only then is this device the person's, so
 * only then can its node say whether to ask and take the answer. Drawn only when the node says to ask.
 *
 * It never holds setup: an answer that was stored opens the app, and one that was not, or takes long, leaves "Open".
 */
@Composable
internal fun RouterStep(s: SetupUiState, held: DirectConnect, onDone: () -> Unit) {
    val state by held.state.collectAsState()
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    LaunchedEffect(state.saving) {
        slow = false
        if (state.saving) { delay(ROUTER_SAVE_WAIT_MS); slow = true }
    }
    val steps = s.steps.map { it.key } + "question"
    StepFlow(
        tag = SetupTags.STEP_ROUTER,
        steps = steps,
        current = steps.last(),
        title = localizedString("mobile.direct_connect_ask_title"),
        onNext = onDone,
        onBack = null,
        nextLabel = localizedString("mobile.setup_apply_open"),
        showNext = slow || state.result != DirectConnectResult.None,
        hero = { SchoolBand() },
        heroContinues = true,
    ) { DirectConnectAnswers(held) }
}
