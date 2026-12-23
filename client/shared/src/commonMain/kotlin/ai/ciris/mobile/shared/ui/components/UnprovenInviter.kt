package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.ceg.unnamedPersonTitle
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.InboxInvite
import androidx.compose.runtime.Composable

/** How much of a stranger's own words is shown as their name. */
private const val CLAIM_MAX = 60

/**
 * Whom an unproven invitation says it is from: `claims_to_be` and nothing else.
 *
 * A KEY is looked up by the key alone: the name this device has for it, and no name where it has none. Anything else is A
 * STRANGER'S WORDS ([strangersWords]). They match nobody: a claim that reads like a contact's name finds no contact, and no
 * code reads this but to show it. Null where there is no claim.
 */
fun claimedName(invite: InboxInvite): String? {
    val claim = invite.claimsToBe?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    PersonNames.known(claim)?.let { return it }
    // A key this device has no name for: an id is not a name.
    if (claim.startsWith("urn:") || (claim.length >= 32 && claim.none { it.isWhitespace() })) return null
    return strangersWords(claim)
}

/**
 * Text a stranger chose, made safe to show: one line, no control characters, none of the invisible ones that turn the
 * direction of what follows or hide (the joiners stay: scripts and emoji need them), at most [CLAIM_MAX] characters. It is
 * drawn as plain text, never as a link.
 */
internal fun strangersWords(text: String): String? = buildString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c.isWhitespace() || c.category == CharCategory.LINE_SEPARATOR || c.category == CharCategory.PARAGRAPH_SEPARATOR ->
                if (isNotEmpty() && last() != ' ') append(' ')
            c == '\u200C' || c == '\u200D' -> append(c)
            c.category == CharCategory.CONTROL || c.category == CharCategory.FORMAT -> Unit
            // The invisible tag characters (U+E0000 and on) are a pair whose first half is this.
            c == '\uDB40' -> i++
            else -> append(c)
        }
        i++
    }
}.take(CLAIM_MAX).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trim().takeIf { it.isNotEmpty() }

/**
 * What an invitation whose sender was not proven is called: "Someone who says they are {who}" (CIRISClient#646), and
 * with no claim "Someone you haven't named yet". Never the contact's name alone, never their key, picture or row.
 * [unprovenWarning] goes with it wherever the person is asked to answer.
 */
@Composable
fun unprovenInviter(invite: InboxInvite): String =
    claimedName(invite)?.let { localizedString("mobile.invite_unproven_who", "who", it) } ?: unnamedPersonTitle()

@Composable
fun unprovenWarning(): String = localizedString("mobile.invite_unproven_cannot_tell")
