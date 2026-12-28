package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.viewmodels.saidNo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A press that was not done, as far as this app knows. */
sealed interface NotDone {
    /**
     * The AI assistant said no. [because] is the bundle's sentence for the reason, where it has one; [words] is what the AI
     * assistant said itself, in its own language, where that sentence doesn't say it.
     */
    data class Declined(val because: String? = null, val words: String? = null) : NotDone

    /** No answer: it isn't known whether it was done. */
    data object Unknown : NotDone

    companion object {
        /**
         * What a call that threw [e] came to. The AI assistant sends no reason id for any of the adapters' refusals: a 403
         * is always about its administrators, not about this device's owner. [safe] takes out of its words what must not
         * be on the screen.
         */
        fun of(e: Throwable, known: (String) -> Boolean = ::bundleHas, safe: (String) -> String = { it }): NotDone {
            if (!saidNo(e)) return Unknown
            if (e is RuntimeActionDeclined) return Declined(e.because, e.message?.takeIf { it.isNotBlank() }?.let(safe))
            val said = e as? AnsweredError
            val refusal = said?.refusal ?: e as? NodeRefusal ?: return Declined()
            val named = refusal.reasonId?.takeIf(known)
            return when {
                named == null && refusal.statusCode == 403 -> Declined(ADMIN_ONLY)
                else -> refusedBecause(refusal, said?.heldKind, said?.carriedSession ?: true, known)?.let { Declined(it) }
                    ?: Declined(words = refusal.detail?.takeIf { it.isNotBlank() }?.let(safe))
            }
        }

        /** What an act on a connector came to; null when it was done. */
        fun of(answer: AgentRead<*>): NotDone? = when (answer) {
            is AgentRead.Ok -> null
            AgentRead.AdminOnly -> Declined(ADMIN_ONLY)
            is AgentRead.Failed -> answer.said?.let { of(it) } ?: Unknown
        }

        /** Who may change what the AI assistant is connected to. */
        const val ADMIN_ONLY = "mobile.adapter_admin_only"

        /** A step of an adapter's setup is taken once: what was given then stays, whatever is given now. */
        const val TAKEN_BEFORE = "mobile.adapter_step_taken"
    }
}

/**
 * The line of a press that was not done: [declined] with the reason in the reader's language, or [unknown]. What the AI
 * assistant said itself stands under the line, as its words. The caller spells both tags out, because they are the card's names.
 */
@Composable
internal fun NotDoneLine(note: NotDone, declined: String, unknown: String, declinedTag: String, unknownTag: String, modifier: Modifier = Modifier) {
    val said = note as? NotDone.Declined
    val line = if (said == null) unknown else listOfNotNull(declined, said.because?.let { localizedString(it) }).joinToString("\n")
    val colors = MaterialTheme.colorScheme
    val ink = if (said == null) colors.onSurfaceVariant else colors.onErrorContainer
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (said == null) colors.surfaceVariant else colors.errorContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(line, Modifier.testable(if (said == null) unknownTag else declinedTag, line), color = ink, style = MaterialTheme.typography.bodyMedium)
            said?.words?.let {
                Text(localizedString("mobile.adapter_own_words", mapOf("words" to it)), color = ink, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
