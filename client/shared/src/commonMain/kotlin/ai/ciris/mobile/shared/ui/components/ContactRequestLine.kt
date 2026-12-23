package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.chat.subtitleKey
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.viewmodels.ChatRequestState
import ai.ciris.mobile.shared.viewmodels.RequestStage
import androidx.compose.runtime.Composable

/**
 * What is said about the request to one person: the same words on their row, under the add's line and in the chat
 * (CSD-005, CSD-091). [reason] is why, when the node said; [canRetry] is whether asking again can help.
 */
class RequestWords(val line: String, val reason: String?, val tone: Tone, val canRetry: Boolean, val canCancel: Boolean = false)

/**
 * Why, in the bundle's words for the node's reason, else the node's own sentence. One of the node's `connect.*` ids this
 * bundle does not have yet is left out: its line stands without it, and an id is not a sentence.
 */
@Composable
private fun reasonOf(state: ChatRequestState): String? =
    state.reasonId?.let { id -> localizedString(id).takeIf { it != id } ?: state.detail ?: id.takeIf { !it.startsWith("connect.") } }

/** Null where there is nothing to say. [who] is the person's name, or null when this device knows none. */
@Composable
fun requestWords(state: ChatRequestState?, who: String?): RequestWords? = when (state?.stage) {
    null, RequestStage.OPEN -> null
    RequestStage.SENDING -> RequestWords(localizedString("mobile.request_sending"), reasonOf(state), Tone.DIM, state.canRetry, state.canCancel)
    RequestStage.WAITING_FOR_THEM -> state.phase.subtitleKey()?.let {
        RequestWords(localizedString(it, "who", who ?: ai.ciris.mobile.shared.ceg.unnamedPerson()), reasonOf(state), Tone.DIM, canRetry = false)
    }
    RequestStage.NOT_SENT -> RequestWords(
        localizedString("mobile.request_not_sent"),
        reasonOf(state), Tone.DANGER, canRetry = true, canCancel = state.canCancel,
    )
    RequestStage.DECLINED -> RequestWords(
        who?.let { localizedString("mobile.request_declined", "who", it) } ?: localizedString("mobile.request_declined_unnamed"),
        null, Tone.DIM, canRetry = false,
    )
    RequestStage.NOT_KNOWN -> RequestWords(
        who?.let { localizedString("mobile.request_not_known", "who", it) } ?: localizedString("mobile.request_not_known_unnamed"),
        null, Tone.DANGER, canRetry = true,
    )
}
