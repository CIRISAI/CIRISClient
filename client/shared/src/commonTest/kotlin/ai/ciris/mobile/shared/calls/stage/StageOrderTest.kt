package ai.ciris.mobile.shared.calls.stage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The order of the tiles, who speaks, and "you're muted" (CSD-134 §2.8), with a clock of the test's own. */
class StageOrderTest {
    @Test
    fun aTileThatStaysKeepsItsPlace() {
        val first = StageOrder.settle(emptyList(), listOf("c", "a", "b"))
        assertEquals(listOf("a", "b", "c"), first, "those already there, by key")
        assertEquals(listOf("a", "b", "c", "0"), StageOrder.settle(first, setOf("0", "c", "b", "a")), "who comes later comes last")
        assertEquals(listOf("a", "c"), StageOrder.settle(first, setOf("c", "a")))
    }

    @Test
    fun whoSpeaksOnAFurtherPageComesIn() {
        val order = listOf("a", "b", "c", "d", "e")
        val spoke = mapOf("a" to 10L, "b" to 50L, "c" to 20L)
        assertEquals(listOf("e", "b", "c", "d", "a"), StageOrder.bringIn(order, 3, "e", spoke, null, 100))
        assertEquals(listOf("a", "e", "c", "d", "b"), StageOrder.bringIn(order, 3, "e", spoke - "b", null, 100), "who never spoke gives way first")
        assertNull(StageOrder.bringIn(order, 3, "b", spoke, null, 100), "already on the page")
        assertNull(StageOrder.bringIn(order, 3, "e", spoke, 100, 100 + StageOrder.SWAP_EVERY_MS - 1), "not twice in three seconds")
        assertEquals("a", StageOrder.bringIn(order, 3, "e", spoke, null, 100, keep = setOf("a"))!![0], "who is picked stays")
        assertNull(StageOrder.bringIn(order, 3, "gone", spoke, null, 100))
    }

    private fun SpeakingSense.say(who: String, from: Long, to: Long, level: Double = 2_000.0) {
        var t = from
        while (t <= to) { heard(who, level, t); t += 20 }
    }

    @Test
    fun speechIsMoreThanAClick() {
        val s = SpeakingSense()
        s.heard("a", 9_000.0, 0); s.heard("a", 9_000.0, 20)
        assertTrue(s.speaking(20).isEmpty())
        s.heard("a", 9_000.0, 40)
        assertEquals(setOf("a"), s.speaking(40).keys)
        assertEquals(setOf("a"), s.speaking(40 + SpeakingSense.GAP_MS).keys, "a breath")
        assertTrue(s.speaking(41 + SpeakingSense.GAP_MS).isEmpty(), "an end")
        s.say("b", 0, 400, level = 60.0)
        assertFalse("b" in s.speaking(400), "a quiet room is not speech")
    }

    @Test
    fun theLargePlaceDoesNotFlicker() {
        val here = setOf("a", "b")
        var p = SpeakerPick().next(mapOf("a" to 0L), here, 1_499)
        assertNull(p.who)
        p = p.next(mapOf("a" to 0L), here, 1_500)
        assertEquals("a", p.who)
        p = p.next(mapOf("b" to 1_600L), here, 4_000)
        assertEquals("a", p.who, "kept for three seconds")
        p = p.next(mapOf("b" to 1_600L), here, 4_500)
        assertEquals("b", p.who)
        assertEquals("b", p.next(emptyMap(), here, 60_000).who, "silence takes nobody away")
        assertEquals("b", p.next(mapOf("a" to 10_000L, "b" to 20_000L), here, 60_000).who, "who has it and still speaks keeps it")
        assertNull(p.next(emptyMap(), setOf("a"), 60_000).who, "who left has it no more")
    }

    @Test
    fun youAreMutedIsSaidOnceForEachTimeOneSpeaks() {
        val m = MutedSpeech()
        fun speak(from: Long, to: Long, muted: Boolean): Boolean {
            var due = false; var t = from
            while (t <= to) { due = m.heard(2_000.0, muted, t); t += 20 }
            return due
        }
        assertFalse(speak(0, 2_000, muted = false))
        assertTrue(speak(2_020, 3_200, muted = true))
        assertFalse(m.heard(0.0, true, 5_000), "silent: it goes")
        assertTrue(speak(5_020, 6_200, muted = true), "and is said again")
        assertFalse(m.heard(2_000.0, false, 6_220), "unmuted")
    }

    @Test
    fun theLevelIsTheMeanOfTheFrame() {
        assertEquals(0.0, SpeakingSense.level(ShortArray(0)))
        assertEquals(100.0, SpeakingSense.level(shortArrayOf(100, -100, 100, -100)))
        assertEquals(32768.0, SpeakingSense.level(shortArrayOf(Short.MIN_VALUE)))
    }
}
