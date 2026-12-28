package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.media.ArrivalGaps.What
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArrivalGapsTest {
    @Test fun eachSendersLongestSilenceSinceTheLastLine() {
        val g = ArrivalGaps()
        assertNull(g.line(0), "nobody yet")
        for (t in 0..5_000L step 20) if (t !in 1_001..1_419L) g.arrived("ada-person", What.VOICE, t)
        for (t in 0..5_000L step 66) g.arrived("ada-person", What.PICTURES, t)
        for (t in 100..5_000L step 20) g.arrived("ben-person", What.VOICE, t)
        assertEquals("1: voice 420 pictures 66 | 2: voice 20", g.line(5_000))
        // Quiet from here: what goes on is counted, and once more in the next line, as long as it is by then.
        assertEquals("1: voice 3000 pictures 3050 | 2: voice 3000", g.line(8_000))
        g.arrived("ada-person", What.VOICE, 9_000)
        assertEquals("1: voice 4000 pictures 5050 | 2: voice 5000", g.line(10_000))
    }

    @Test fun whatIsGoneIsLeftOutAndTheOthersKeepTheirNumbers() {
        val g = ArrivalGaps()
        g.arrived("a", What.VOICE, 0)
        g.arrived("b", What.VOICE, 29_990); g.arrived("b", What.SCREEN, 29_990)
        assertEquals("2: voice 20 screen 20", g.line(30_010))
        assertNull(g.line(90_000))
        g.arrived("a", What.VOICE, 90_000)
        assertEquals("1: voice 90000", g.line(90_010), "and says how long it was gone")
    }
}
