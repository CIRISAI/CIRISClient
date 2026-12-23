package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.Presentation
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.chatEntryText
import ai.ciris.mobile.shared.models.chat.presentationOf
import ai.ciris.mobile.shared.models.chat.heldWords
import ai.ciris.mobile.shared.models.chat.unopenedText
import ai.ciris.mobile.shared.viewmodels.RoomRow

/**
 * **Select all, then copy, gives the whole conversation** (CSD-091 §2, CIRISClient#586).
 *
 * The transcript is selectable (a `SelectionContainer` around it): drag across messages and
 * copy, or select all. But the list composes only the rows on screen, so the selection's own
 * select-all reaches only those. A person who presses select-all in a chat means all of it, so
 * the screen remembers the press ([TranscriptCopyKeys]) and the copy that follows is the whole
 * conversation, in order, built here from what the rows say: who, when, and the words.
 */
internal data class CopyLine(val who: String?, val time: String?, val text: String)

/** The conversation as plain text: a "who · when" line, then the words; one blank line between rows. */
internal fun transcriptCopyText(lines: List<CopyLine>): String =
    lines.filter { it.text.isNotBlank() }.joinToString("\n\n") { l ->
        val head = listOfNotNull(l.who?.takeIf { it.isNotBlank() }, l.time?.takeIf { it.isNotBlank() }).joinToString(" · ")
        if (head.isEmpty()) l.text else "$head\n${l.text}"
    }

/**
 * Each row of [timeline] as the screen writes it, through [tr] (a key and its parameters to the
 * sentence in the person's language). The rules are the rows' own in `ChatScreen.kt`: the sender
 * as `MessageRow` names it, a file added, a call started and a note as their rows say them, and a
 * message whose body did not open as its sentence. A row with no words is left out.
 */
internal fun transcriptCopyLines(
    timeline: List<RoomRow>,
    names: RoomNames,
    tr: (String, Map<String, String>) -> String,
    fileTitle: (RoomRow.FileAdded) -> String,
): List<CopyLine> = timeline.mapNotNull { row ->
    fun person(key: String, person: String?, mine: Boolean, served: String?): String {
        val n = names.resolve(key, person, mine, served)
        return n.name ?: tr("mobile.chat_sender_unnamed", mapOf("key" to n.shortKey))
    }
    when (row) {
        is RoomRow.FileAdded -> {
            val author = person(row.entry.authorKeyId, null, row.mine, null)
            val name = fileTitle(row)
            val held = heldWords(row.entry.unopenedReason, row.entry.moderation, file = true)?.sentence(tr)
            val text = when {
                row.entry.nameUnread && !row.mine -> tr("mobile.chat_file_added_unread", mapOf("who" to author))
                row.mine && row.entry.nameUnread -> listOfNotNull(tr("mobile.chat_you", emptyMap()), name.takeIf { held == null }).joinToString(" · ")
                row.mine -> tr("mobile.chat_file_added_you", mapOf("name" to name))
                else -> tr("mobile.chat_file_added", mapOf("who" to author, "name" to name))
            }
            CopyLine(null, null, listOfNotNull(text, held).joinToString(" · "))
        }
        is RoomRow.Message -> {
            val m = row.message
            when {
                m.isSystemEntry -> CopyLine(null, messageTime(m.assertedAt), chatEntryText(m) { key -> tr(key, emptyMap()) })
                m.isCallRow -> {
                    val who = if (m.mine) tr("mobile.chat_you", emptyMap())
                    else person(m.speakerKeyId, m.authorPerson, m.mine, m.authorName)
                    CopyLine(null, messageTime(m.assertedAt), tr("mobile.call_notice", mapOf("who" to who)))
                }
                m.isWordless -> null
                else -> CopyLine(senderOf(m, names, tr, ::person), messageTime(m.assertedAt), messageWords(m, tr))
            }
        }
    }
}

private fun senderOf(
    m: CegChatMessage,
    names: RoomNames,
    tr: (String, Map<String, String>) -> String,
    person: (String, String?, Boolean, String?) -> String,
): String = when (presentationOf(m)) {
    Presentation.OwnMessage -> tr("mobile.chat_you", emptyMap())
    Presentation.OwnAgentMessage -> tr("mobile.chat_your_agent", emptyMap())
    Presentation.OtherAgentMessage -> tr("mobile.chat_an_agent", emptyMap())
    Presentation.UnresolvedAuthorMessage -> tr("mobile.chat_resolving_author", emptyMap())
    else -> if (m.author?.isNotBlank() == true) person(m.speakerKeyId, m.authorPerson, m.mine, m.authorName)
    else tr("mobile.chat_them", emptyMap())
}

private fun messageWords(m: CegChatMessage, tr: (String, Map<String, String>) -> String): String {
    val locked = unopenedText(m)
    if (locked != null) return listOfNotNull(locked.sentence(tr), locked.detail).joinToString("\n")
    val file = m.file?.let { f -> listOf(f.name, inlineFileSize(f.size)).filter { it.isNotBlank() }.joinToString(" · ") }
    return listOfNotNull(m.body.takeIf { it.isNotEmpty() }, file).joinToString("\n")
}

/**
 * The keys the transcript answers, on a keyboard (desktop, a tablet's): Ctrl+A (Cmd+A on a Mac
 * or an iPad) marks the whole conversation selected; the next Ctrl+C or Cmd+C copies all of it.
 * Any press of the pointer, or any other key, ends that: a selection made by hand is copied
 * by the selection itself.
 */
internal class TranscriptCopyKeys {
    var allSelected: Boolean = false
        private set

    enum class Act { NONE, COPY_ALL }

    /** A key went down. [command] is Ctrl or Cmd held; [key] is the letter, lower case, or null for any other key. */
    fun keyDown(command: Boolean, key: Char?): Act {
        if (command && key == 'a') { allSelected = true; return Act.NONE }
        if (command && key == 'c' && allSelected) return Act.COPY_ALL
        // Ctrl or Cmd by itself, pressed on the way to C, keeps the mark.
        if (key == null && command) return Act.NONE
        allSelected = false
        return Act.NONE
    }

    fun pointerPressed() { allSelected = false }
}
