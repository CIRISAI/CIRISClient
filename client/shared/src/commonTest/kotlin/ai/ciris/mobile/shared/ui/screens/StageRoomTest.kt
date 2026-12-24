package ai.ciris.mobile.shared.ui.screens

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * CSD-134 §2.8: on a stage too low for everything nothing stands over another thing. What goes first is what a person can
 * do without, and it goes in one order from a high page to a low one: nothing comes back while the page gets lower.
 */
class StageRoomTest {
    private fun room(free: Int, notice: Int? = null, many: Boolean = false) = stageRoom(free.dp, worded = 72.dp, bare = 52.dp, notice = notice?.dp, many = many)

    @Test
    fun theWordsGoFirstThenTheLineWithThePagesAndTheNoticeWaitsLast() {
        assertEquals(
            listOf(
                StageRoom(words = true, notice = true, pages = true), StageRoom(words = false, notice = true, pages = true),
                StageRoom(words = false, notice = true, pages = false), StageRoom(words = false, notice = false, pages = false),
            ),
            (900 downTo 0).map { room(it, notice = 100, many = true) }.distinct(),
        )
    }

    @Test
    fun whatStandsFitsBetweenTheTopLineAndTheFoot() {
        for (free in 0..900) for (notice in listOf(null, 42, 100, 160)) for (many in listOf(false, true)) {
            val r = room(free, notice, many)
            val told = if (r.notice) notice ?: 0 else 0
            val pages = if (many && r.pages) 56 else 0
            // The controls stand even where the page is lower than they are.
            assertTrue((if (r.words) 72 else 52) + told + pages <= maxOf(free, 52), "$free dp, notice $notice, many $many: $r")
            if (r.words) assertTrue(r.notice && (r.pages || !many), "$free: the words are the first to go: $r")
        }
    }

    @Test
    fun withoutANoticeNoneWaits() {
        for (free in 0..900) assertTrue(room(free).notice, "$free")
    }

    @Test
    fun aRowOfPicturesNeedsMoreRoomThanTheOneThatIsThePage() {
        assertTrue(room(free = 150).words)
        assertTrue(!room(free = 150, many = true).words)
    }
}
