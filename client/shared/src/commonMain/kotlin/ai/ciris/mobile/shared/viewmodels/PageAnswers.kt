package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * What one request came to: its answer, or what it threw. A request cut off because its page was left came to nothing:
 * that is thrown on, so nobody writes anything of it. A time limit inside the request is a failure like any other.
 */
internal suspend fun <T> answerTo(request: suspend () -> T): Result<T> = try {
    Result.success(request())
} catch (e: Exception) {
    currentCoroutineContext().ensureActive()
    Result.failure(e)
}

/**
 * Did the one asked say no, so that nothing was done? Anything else leaves it open: no answer, a time limit, a 5xx but
 * "I don't do that" (a 501), or a bare 404, which is this device saying that nobody is there to pass the request on to.
 * An AI assistant without the route says "Not Found" and nothing else: bare, too.
 */
internal fun saidNo(e: Throwable): Boolean {
    if (e is RuntimeActionDeclined) return true
    val said = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal ?: return false
    val nobodyThere = said.statusCode == 404 && said.reasonId == null && (said.detail == null || said.detail == "Not Found")
    return (said.statusCode in 400..499 || said.statusCode == 501) && said.statusCode != 408 && !nobodyThere
}

/** The same failure without the exception's own English: the page says it in the person's language. */
internal fun ReadFailure.withoutDetail(): ReadFailure = when (this) {
    is ReadFailure.NotOnThisNode -> copy(detail = null)
    is ReadFailure.Refused -> copy(detail = null)
    is ReadFailure.Failed -> copy(detail = null)
}
