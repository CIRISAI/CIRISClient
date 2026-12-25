package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.saysNotDone
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.stateWord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/**
 * One read of a page, as far as it has come. Asking again puts it back to [Pending], so nothing of an old answer is drawn
 * while the next one is out or after it failed (CSD/5 L3). A failure keeps why, never an English sentence.
 */
sealed interface Reading<out T> {
    data object Idle : Reading<Nothing>
    data object Pending : Reading<Nothing>
    data class Answered<T>(val value: T) : Reading<T>
    data class NotAnswered(val failure: ReadFailure) : Reading<Nothing>
}

/** What was answered; null while nothing was asked, while the read is out, and after it failed. */
fun <T> Reading<T>.answer(): T? = (this as? Reading.Answered)?.value

/** Why nothing was read; null unless the read failed. */
fun Reading<*>.failure(): ReadFailure? = (this as? Reading.NotAnswered)?.failure

/** The word a block's state tag carries for this read; [answered] gives it for an answer. */
fun <T> Reading<T>.stateWord(answered: (T) -> String): String = when (this) {
    Reading.Idle -> "idle"
    Reading.Pending -> "loading"
    is Reading.Answered -> answered(value)
    is Reading.NotAnswered -> failure.stateWord()
}

/**
 * Asks, and gives what came of it. A read whose visit ended is cancelled: that is no failure, and nothing is written of it.
 * The exception's own English stays out: a page draws the bundle's sentence for the failure.
 */
suspend fun <T> readingOf(ask: suspend () -> T): Reading<T> = try {
    Reading.Answered(ask())
} catch (e: CancellationException) {
    // A time limit inside the call is a cancellation as well, and a read that failed.
    if (!currentCoroutineContext().isActive) throw e
    Reading.NotAnswered(ReadFailure.Failed(null))
} catch (e: Exception) {
    Reading.NotAnswered(
        when (val failure = ReadFailure.of(e)) {
            is ReadFailure.NotOnThisNode -> failure.copy(detail = null)
            is ReadFailure.Refused -> failure.copy(detail = null)
            is ReadFailure.Failed -> failure.copy(detail = null)
        }
    )
}

/** What is known of a write the AI assistant did not confirm. The two are never drawn alike. */
sealed interface NotDone {
    /** It said no, so nothing was done. [because] is the bundle's key for its reason, where the bundle has one. */
    data class Declined(val because: String? = null) : NotDone

    /** No answer, or one that does not say: it may have been done. */
    data object NotKnown : NotDone

    companion object {
        /**
         * A 4xx is a no. Not a bare 404: that is this device saying there is no AI assistant behind it now, which says
         * nothing about the write. A 5xx is no answer to it either: the AI assistant says one for a write it did make.
         */
        fun of(e: Throwable): NotDone {
            val answered = e as? AnsweredError ?: return NotKnown
            val refusal = answered.refusal
            val bare = refusal.statusCode == 404 && refusal.reasonId == null && refusal.detail == null
            if (saysNotDone(refusal)) return Declined(brokeBecause(refusal))
            if (refusal.statusCode !in 400..499 || bare) return NotKnown
            return Declined(refusedBecause(refusal, answered.heldKind, answered.carriedSession))
        }
    }
}

/** Sends a write, once: null when the AI assistant confirmed it, else what is known of it. */
suspend fun outcomeOf(send: suspend () -> Unit): NotDone? = try {
    send()
    null
} catch (e: CancellationException) {
    if (!currentCoroutineContext().isActive) throw e
    NotDone.NotKnown
} catch (e: Exception) {
    NotDone.of(e)
}
