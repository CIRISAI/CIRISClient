package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * One read of a page, in the four states a card gives every read (`FSD/CSD5.md`): not asked, out, failed, answered.
 *
 * Only [Ok] holds an answer, so a page that asks again, or whose read failed, has no earlier answer left to draw
 * (CSD/5 L3). A refusal is a [Failed] whose failure says why ([ReadFailure.Refused]).
 */
sealed interface PageRead<out T> {
    data object Idle : PageRead<Nothing>
    data object Loading : PageRead<Nothing>
    data class Failed(val failure: ReadFailure) : PageRead<Nothing>
    data class Ok<T>(val answer: T) : PageRead<T>
}

/** The answer, when there is one. */
val <T> PageRead<T>.answer: T? get() = (this as? PageRead.Ok<T>)?.answer

/** Why there is none, when the read failed or was refused. */
val PageRead<*>.failure: ReadFailure? get() = (this as? PageRead.Failed)?.failure

/** On a route every device serves, a 404 is a read that failed ([servedEverywhere]). */
fun <T> PageRead<T>.servedEverywhere(): PageRead<T> =
    if (this is PageRead.Failed) PageRead.Failed(failure.servedEverywhere()) else this

/**
 * Asks, and says what came of it. The end of the visit is no answer: a read that was cancelled with its page passes
 * the cancel on, so it writes nothing into the next visit (CIRISClient#701). A request that gave up by itself is a read
 * that failed.
 *
 * The log hears what may be said of the exception ([errorForLog], [what] under [tag]). The page gets the failure without its words, so a block
 * that draws a failure's detail has no status code and no English of the device to draw.
 */
suspend fun <T> pageReadOf(tag: String, what: String, ask: suspend () -> T): PageRead<T> = try {
    PageRead.Ok(ask())
} catch (e: CancellationException) {
    currentCoroutineContext().ensureActive()
    PlatformLogger.w(tag, "$what gave up: ${errorForLog(e)}")
    PageRead.Failed(pageFailureOf(e))
} catch (e: Exception) {
    PlatformLogger.w(tag, "$what failed: ${errorForLog(e)}")
    PageRead.Failed(pageFailureOf(e))
}

/** The failure as a page may draw it: which one, and the sentence for its reason; the exception's words stay in the log. */
internal fun pageFailureOf(e: Throwable): ReadFailure = when (val why = ReadFailure.of(e)) {
    is ReadFailure.NotOnThisNode -> why.copy(detail = null)
    is ReadFailure.Refused -> why.copy(detail = null)
    is ReadFailure.Failed -> why.copy(detail = null)
}
