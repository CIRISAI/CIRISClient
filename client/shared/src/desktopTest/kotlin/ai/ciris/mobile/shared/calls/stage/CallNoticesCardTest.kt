package ai.ciris.mobile.shared.calls.stage

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The card's `call.line` and the app's notices name the same things (CSD-134 §2.8): a line with no place fails here. */
class CallNoticesCardTest {
    private val card: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "FSD/CSD/CSD-134-calls.md") }.first { it.exists() }

    @Test
    fun everyLineOfTheCardHasAPlace() {
        val block = Regex("""\n      line:\s*\{type: enum, values: \[([^\]]*)]""").find(card.readText())
        val lines = block!!.groupValues[1].split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        assertTrue(lines.size > 10, "the card's line was not read: $lines")
        val notices = NoticeKind.entries.mapNotNull { it.line }
        assertEquals(notices.size, notices.toSet().size, "two notices for one line")
        assertEquals(lines, notices.toSet() + NoticeKind.STATUS_LINES + NoticeKind.NOT_LINES)
    }
}
