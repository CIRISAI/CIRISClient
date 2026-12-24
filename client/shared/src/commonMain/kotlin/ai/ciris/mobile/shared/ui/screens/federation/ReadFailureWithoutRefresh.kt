package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.listState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A read that failed where there is nothing to refresh. The shared failure block says "Try refreshing", which such a place
 * can't do; [again] is what a person can do there instead. The sentence for a cause the device named stays its own.
 */
@Composable
internal fun ReadFailureWithoutRefresh(failure: ReadFailure, tag: String, again: String, modifier: Modifier = Modifier) {
    val reason = (failure as? ReadFailure.Refused)?.textKey ?: (failure as? ReadFailure.Failed)?.because
    StateBlock(
        state = failure.listState(
            notOnThisNode = localizedString("mobile.state_not_on_this_node"),
            failedTitle = localizedString("mobile.state_read_failed"),
            failedBody = again,
            said = reason?.let { localizedString(it) }.orEmpty(),
        ),
        tag = tag,
        modifier = modifier,
        inline = true,
    )
}
