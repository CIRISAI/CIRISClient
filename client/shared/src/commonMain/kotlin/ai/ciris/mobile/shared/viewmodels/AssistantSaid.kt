package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.api.refusedBecause

/**
 * What a write to the AI assistant came to when it was not done, or when that isn't known (CSD/5 L3: the two are never
 * drawn alike). A write that was done says nothing here: what it changed is read again and drawn.
 */
sealed interface AssistantSaid {
    /**
     * The AI assistant answered no, so it was not done. [why] is its reason in words to show, null when it gave none:
     * the bundle's sentence, else its own English. [reasonKey] is only the first, for a page that draws no other.
     */
    data class Declined(val why: String?, val reasonKey: String? = null) : AssistantSaid

    /** No answer, or one that doesn't say: it may have been done. */
    data object Unknown : AssistantSaid

    companion object {
        /**
         * A 4xx is its no, and so is a 200 whose `success` is false. Not a bare 404: this device gives one when no AI
         * assistant is behind it now, which says nothing about the write. A 5xx is no answer to it either: the AI
         * assistant gives one for a write that it did make.
         */
        fun of(e: Throwable): AssistantSaid {
            if (e is RuntimeActionDeclined) return Declined(declinedBecause(e))
            val answered = e as? AnsweredError ?: return Unknown
            val answer = answered.refusal
            val bare = answer.statusCode == 404 && answer.reasonId == null && (answer.detail.isNullOrBlank() || answer.detail == NO_SUCH_ROUTE)
            if (answer.statusCode !in 400..499 || answer.statusCode == 408 || bare) return Unknown
            return Declined(declinedBecause(e), refusedBecause(answer, answered.heldKind, answered.carriedSession))
        }

        /** What the AI assistant's framework says of a route it doesn't have: no word about the write. */
        private const val NO_SUCH_ROUTE = "Not Found"
    }
}
