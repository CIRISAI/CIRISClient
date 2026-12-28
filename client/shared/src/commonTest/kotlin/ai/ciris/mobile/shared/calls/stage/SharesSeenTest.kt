package ai.ciris.mobile.shared.calls.stage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** CSD-134 §2.8, "A shared screen": one that brings no picture gives its place back, and has it again with the next. */
class SharesSeenTest {
    private val seen = SharesSeen()
    private fun has(at: Long, pictured: Boolean = false, drawn: Boolean = true) = seen.has("s", pictured, drawn, at, 3_000)

    @Test fun oneThatNeverBroughtAPictureWaitsFiveSeconds() {
        assertTrue(has(0)); assertTrue(has(4_900))
        assertFalse(has(5_000))
        assertEquals(setOf("s"), seen.waiting(), "and it is decoded all the same")
        assertTrue(has(9_000, pictured = true), "back with its first picture")
        assertEquals(emptySet(), seen.waiting())
    }

    /** Its last picture stood for 3 s already when it went. */
    @Test fun oneThatStopsWaitsFiveSecondsFromItsLastPicture() {
        has(0); assertTrue(has(20_000, pictured = true))
        assertTrue(has(21_900)); assertFalse(has(22_000))
    }

    /** What is not drawn is not decoded, so that there is no picture says nothing. */
    @Test fun whereItsPlaceIsNotDrawnNoTimeGoesBy() {
        assertTrue(has(0)); assertTrue(has(60_000, drawn = false)); assertTrue(has(64_000)); assertFalse(has(65_000))
        assertFalse(has(66_000, drawn = false), "one that is away stays away until it brings a picture")
    }

    @Test fun oneThatEndedIsForgotten() {
        has(0); has(5_000); seen.keep(emptySet())
        assertEquals(emptySet(), seen.waiting())
        assertTrue(has(6_000), "shared again it waits anew")
    }
}
