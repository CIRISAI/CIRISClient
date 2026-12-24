package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.listState
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.viewmodels.AssistantSaid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The line a write leaves when it was not done, with the AI assistant's reason, or when that isn't known. */
@Composable
fun assistantSaidText(said: AssistantSaid): String = when (said) {
    is AssistantSaid.Declined -> localizedString(
        "mobile.assistant_did_not_do",
        mapOf("why" to (said.why ?: localizedString("partnership_queue.reason_none"))),
    )
    AssistantSaid.Unknown -> localizedString("mobile.data_act_no_answer")
}

/** The bundle's sentence for the reason the answer named, null when it named none. */
internal fun ReadFailure.reasonKey(): String? = when (this) {
    is ReadFailure.Refused -> textKey
    is ReadFailure.Failed -> because
    is ReadFailure.NotOnThisNode -> null
}

/**
 * A read that gave nothing, on a page whose card has ONE state for all of that (`__error`), with its reason in it. What the
 * failure itself says is English and names a status code: that is for the log, where the view model puts it.
 */
@Composable
fun NotAnsweredBlock(failure: ReadFailure, tag: String, modifier: Modifier = Modifier) {
    val reason = failure.reasonKey()
    val state = failure.servedEverywhere().listState(
        notOnThisNode = "",
        failedTitle = localizedString("mobile.state_read_failed"),
        failedBody = localizedString("mobile.state_read_failed_body"),
        said = reason?.let { localizedString(it) }.orEmpty(),
    )
    StateBlock(
        state = if (state is ListState.Error) state.copy(detail = null) else state,
        tag = tag,
        modifier = modifier,
        inline = true,
    )
}

/** Something a press asked for that got no answer, or a no: the reason, else that it can be tried again. */
@Composable
fun askFailedText(failure: ReadFailure): String = localizedString(failure.reasonKey() ?: "mobile.that_failed_try_again")
