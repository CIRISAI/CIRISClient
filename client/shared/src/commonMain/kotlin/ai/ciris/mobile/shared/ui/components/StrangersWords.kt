package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.models.federation.InboxInvite

/** How much of a stranger's own words is shown. */
private const val WORDS_MAX = 60

/**
 * Text a stranger chose, made safe to show: one line, no control characters, none of the invisible ones that turn the
 * direction of what follows or hide (the joiners stay: scripts and emoji need them), at most [WORDS_MAX] characters. It is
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
}.take(WORDS_MAX).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trim().takeIf { it.isNotEmpty() }

/** Every mark that could close a quotation early. The apostrophe stays: names have one. */
private val QUOTE_MARKS = setOf('"', '\u201C', '\u201D', '\u201E', '\u201F', '\u00AB', '\u00BB', '\u300C', '\u300D', '\u300E', '\u300F', '\uFF02')

/**
 * What an invitation calls its group, always in quotation marks: free text the person who invited chose, proven or not
 * (CIRISClient#646). It is their words, so it is never a row's title or a person's name, and it is looked up nowhere. Null
 * when there is none to show.
 */
fun invitedGroupName(invite: InboxInvite): String? =
    invite.groupName?.let { strangersWords(it.filterNot { c -> c in QUOTE_MARKS }) }?.let { "\u201C$it\u201D" }

/**
 * An invitation's row: WHO invited is the title, and the group's name is only ever the line under it that says whose words
 * it is ([called]), so a group named like a contact, or like a sentence of this app, reads as neither.
 */
internal data class InviteRowText(val title: String, val secondary: String?)

internal fun inviteRowText(invite: InboxInvite, whoInvited: String, called: (String) -> String) =
    InviteRowText(title = whoInvited, secondary = invitedGroupName(invite)?.let(called))
