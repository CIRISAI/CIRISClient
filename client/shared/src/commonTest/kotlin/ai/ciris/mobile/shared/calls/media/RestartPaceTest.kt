package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertEquals

class RestartPaceTest {
    @Test fun itSlowsDownAndNeverGivesUp() {
        val p = RestartPace()
        var now = 0L
        val at = mutableListOf<Long>()
        // The system stops it again each time, for ten minutes.
        while (now < 600_000) { val w = p.waitMs(now); if (w == 0L) at += now else now += w; if (w == 0L) now += 1 }
        assertEquals(listOf(0L, 300L, 1_300L, 3_300L, 8_300L, 13_300L), at.take(6))
        assertEquals(true, at.zipWithNext().drop(3).all { (a, b) -> b - a == 5_000L }, "then every five seconds, to the end")
        assertEquals(true, at.last() > 594_000, "the last one at ${at.last()} ms")
    }

    @Test fun afterAQuietWhileItIsQuickAgain() {
        val p = RestartPace()
        assertEquals(0, p.waitMs(0)); assertEquals(0, p.waitMs(300)); assertEquals(1_000, p.waitMs(300))
        assertEquals(0, p.waitMs(300 + RestartPace.QUIET_MS))
        assertEquals(300, p.waitMs(300 + RestartPace.QUIET_MS))
    }
}
