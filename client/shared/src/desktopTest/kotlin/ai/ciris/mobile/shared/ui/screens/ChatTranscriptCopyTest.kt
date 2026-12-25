package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.viewmodels.RoomRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **Select all in a chat, then copy, gives every message in order, with who and when**
 * (CSD-091 §2, CIRISClient#586). The owner could copy one bubble at a time: the transcript
 * was not selectable at all, and a selection around a lazy list reaches only the rows on
 * screen.
 */
class ChatTranscriptCopyTest {
    private val strings = mapOf(
        "mobile.chat_you" to "You",
        "mobile.chat_sender_unnamed" to "Member {key}",
        "mobile.call_notice" to "{who} started a call",
    )
    private val tr: (String, Map<String, String>) -> String = { k, p ->
        p.entries.fold(strings[k] ?: k) { s, (name, v) -> s.replace("{$name}", v) }
    }
    private val pair = RoomNames(RoomRosterRead.NotAsked, emptyMap(), pairName = "Sam", isPair = true)

    private fun msg(id: String, body: String, mine: Boolean, at: String) = RoomRow.Message(
        CegChatMessage(
            attestationId = id, body = body, mine = mine, assertedAt = at,
            author = if (mine) "rk-me" else "rk-sam",
            authorKind = CegChatMessage.AUTHOR_KIND_PERSON,
        ),
    )

    @Test fun aThousandMessagesCopyAsOneConversationInOrder() {
        val timeline = (1..1_000).map { i -> msg("m$i", "line $i", mine = i % 2 == 0, at = "2026-12-19 10:${i % 60}") }
        val text = transcriptCopyText(transcriptCopyLines(timeline, pair, tr) { "" })
        val blocks = text.split("\n\n")
        assertEquals(1_000, blocks.size, "every message is in the copy, not only the ones on screen")
        assertEquals("Sam · 2026-12-19 10:1\nline 1", blocks.first())
        assertEquals("You · 2026-12-19 10:40\nline 1000", blocks.last())
    }

    @Test fun aCallRowReadsAsItsLineAndAWordlessRowIsLeftOut() {
        val call = RoomRow.Message(CegChatMessage(attestationId = "c", mine = true, dimension = CegChatMessage.DIMENSION_CALL, assertedAt = "t"))
        val text = transcriptCopyText(transcriptCopyLines(listOf(call, msg("m", "", mine = false, at = "t2")), pair, tr) { "" })
        assertTrue(text.startsWith("t\nYou started a call"), text)
        assertFalse("t2" in text, "a row with no words was copied as an empty block: $text")
    }

    @Test fun selectAllThenCopyCopiesEverythingAndAPressEndsIt() {
        val keys = TranscriptCopyKeys()
        assertEquals(TranscriptCopyKeys.Act.NONE, keys.keyDown(command = true, key = 'c'), "copy without select-all is the selection's own")
        keys.keyDown(command = true, key = 'a')
        assertTrue(keys.allSelected)
        keys.keyDown(command = true, key = null) // Ctrl or Cmd pressed again on the way to C
        assertEquals(TranscriptCopyKeys.Act.COPY_ALL, keys.keyDown(command = true, key = 'c'))
        keys.pointerPressed() // a click or a drag starts a selection by hand
        assertEquals(TranscriptCopyKeys.Act.NONE, keys.keyDown(command = true, key = 'c'))
        keys.keyDown(command = true, key = 'a')
        keys.keyDown(command = false, key = '?') // typing anything else ends it
        assertEquals(TranscriptCopyKeys.Act.NONE, keys.keyDown(command = true, key = 'c'))
    }

    @Test fun theTranscriptIsInsideASelection() {
        // The list itself, not each bubble: one selection spans every message drawn.
        val src = java.io.File("src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/ChatScreen.kt").readText()
        val list = src.indexOf("testable(\"chat_transcript\")")
        assertTrue(list > 0, "the transcript's tag moved: ChatScreen.kt no longer has chat_transcript")
        val opened = src.lastIndexOf("SelectableTranscript(", list)
        assertTrue(opened > 0 && src.indexOf("LazyColumn(", opened) in opened..list, "the chat transcript is not inside its selection")
        // With a pointer it is one. A finger's long press opens the message's menu instead, and Select text is in there (CSD-091 section 2.5).
        val body = src.substringAfter("private fun SelectableTranscript(").substringBefore("\n}")
        assertTrue("if (pointer) androidx.compose.foundation.text.selection.SelectionContainer(" in body, body)
    }
}
