package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Why a read produced no reading.
 *
 * CSD/3 §2.2 and [StateBlock]: error and empty never look alike, and a value
 * that was not read is never drawn as a reading. Three distinct outcomes, because
 * they are claims about different things:
 *
 *  * [NotOnThisNode] — the host has no such route. A fact about the NODE
 *    ("this node doesn't have X"), not about the person ("you have nothing").
 *  * [Refused] — the host answered, and the answer is no: the AI assistant is
 *    stopped, the session has ended, the account may not see this. Asking again
 *    changes nothing until the reason does, so the reason is what is drawn.
 *  * [Failed] — the host was asked and the read failed.
 *
 * Carried inside the data objects the screens already receive, so a screen can
 * render it without its caller threading a second parameter through.
 */
sealed interface ReadFailure {
    /** What the system said, in its own words: for the log, and never drawn on a page (CSD-149 §2.2). */
    val detail: String?

    /** [because]: the sentence for the reason the device gave, when it gave one. */
    data class NotOnThisNode(override val detail: String? = null, val because: String? = null) : ReadFailure

    /** [because]: the sentence for a cause the device named itself (a 5xx with a reason id), when there is one. */
    data class Failed(override val detail: String?, val because: String? = null) : ReadFailure

    /** [textKey] is the sentence that says why, in the bundle's words; never the device's English. */
    data class Refused(val textKey: String, override val detail: String? = null) : ReadFailure

    companion object {
        private val HTTP_404 = Regex("""\b404\b""")

        /**
         * Classify a thrown read. A served 404 without a reason means the route is absent on
         * this host; an answer that is no is a refusal; everything else is a failed read.
         */
        fun of(e: Throwable): ReadFailure {
            val message = e.message
            val answer = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal
            val refused = answer?.let { refusedBecause(it, (e as? AnsweredError)?.heldKind, (e as? AnsweredError)?.carriedSession ?: true) }
            return when {
                e is RouteNotOnThisHost -> NotOnThisNode(message)
                refused != null -> Refused(refused, message)
                answer != null && answer.statusCode == 404 && answer.reasonId == null -> NotOnThisNode(message)
                answer == null && message != null && HTTP_404.containsMatchIn(message) -> NotOnThisNode(message)
                else -> Failed(message ?: e::class.simpleName, because = answer?.let { brokeBecause(it) })
            }
        }
    }
}

/**
 * What a value that was not read draws as. One glyph, never a number: a zero,
 * a "WORK" or a 1.00 standing in for an absent value is a reading nobody took.
 */
const val NOT_READ = "—"

/** The word a state tag carries for this outcome, the same on every page. */
fun ReadFailure.stateWord(): String = when (this) {
    is ReadFailure.NotOnThisNode -> "not_on_this_node"
    is ReadFailure.Refused -> "refused"
    is ReadFailure.Failed -> "error"
}

/**
 * For a route every device serves itself: a 404 there is no fact about the device but a read that failed, and is never
 * drawn as "it belongs to an AI assistant".
 */
fun ReadFailure.servedEverywhere(): ReadFailure = if (this is ReadFailure.NotOnThisNode) ReadFailure.Failed(detail) else this

/**
 * The [ListState] a [ReadFailure] renders as. Pure, so the distinction is testable without Compose. [said] is the
 * sentence for the reason the device gave: why it refused, or what is wrong with it.
 */
fun ReadFailure.listState(notOnThisNode: String, failedTitle: String, failedBody: String?, said: String = ""): ListState =
    when (this) {
        is ReadFailure.NotOnThisNode -> ListState.Empty(notOnThisNode, glyph = GlyphName.INFO)
        is ReadFailure.Refused -> ListState.Empty(said, glyph = GlyphName.LOCK)
        is ReadFailure.Failed ->
            if (because != null) ListState.Error(title = said)
            else ListState.Error(title = failedTitle, body = failedBody)
    }

/**
 * A read that gave nothing, for a page that names the tag itself: the sentence for the reason the device gave, else that
 * it couldn't be read.
 */
@Composable
fun ReadFailure.inWords(): ListState {
    val reason = (this as? ReadFailure.Refused)?.textKey ?: (this as? ReadFailure.Failed)?.because
    return if (reason != null) ListState.Error(localizedString(reason))
    else ListState.Error(localizedString("mobile.state_read_failed"), localizedString("mobile.state_read_failed_body"))
}

/**
 * Renders a [ReadFailure]. Tags: `<tagPrefix>_not_on_this_node` for an absent
 * route, [refusedTag] for a refusal, `<tagPrefix>_error` for a failed read:
 * three tags, so a flow can tell them apart without reading copy. [refusedTag] is
 * spelled out at every call, because it is the name the page's card gives the state
 * (`state_<page>_<block>__refused`); null only where the card says no refusal can
 * come, and one that comes all the same is then drawn under `<tagPrefix>_error`.
 * [namedTag] is for a card that keeps a failure whose cause the device named
 * ([ReadFailure.Failed.because]) apart from one without a cause (`…__unknown`).
 * A page that can't be refreshed says in [failedBody] what a person can do there after a failed read, or gives them [action] to press;
 * null where what was read before stays on the page.
 */
@Composable
fun ReadFailureBlock(
    failure: ReadFailure,
    tagPrefix: String,
    refusedTag: String?,
    modifier: Modifier = Modifier,
    notOnThisNode: String = localizedString("mobile.state_not_on_this_node"),
    inline: Boolean = false,
    namedTag: String? = null,
    failedBody: String? = localizedString("mobile.state_read_failed_body"),
    action: (@Composable () -> Unit)? = null,
) {
    val tag = when (failure) {
        is ReadFailure.NotOnThisNode -> "${tagPrefix}_not_on_this_node"
        is ReadFailure.Refused -> refusedTag ?: "${tagPrefix}_error"
        is ReadFailure.Failed -> namedTag.takeIf { failure.because != null } ?: "${tagPrefix}_error"
    }
    val reason = (failure as? ReadFailure.Refused)?.textKey ?: (failure as? ReadFailure.Failed)?.because
    StateBlock(
        state = failure.listState(
            notOnThisNode = (failure as? ReadFailure.NotOnThisNode)?.because?.let { localizedString(it) } ?: notOnThisNode,
            failedTitle = localizedString("mobile.state_read_failed"),
            failedBody = failedBody,
            said = reason?.let { localizedString(it) }.orEmpty(),
        ),
        tag = tag,
        modifier = modifier,
        inline = inline,
        action = action,
    )
}
