package ai.ciris.mobile.shared.calls.stage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A call told to the stage's director in a line each (CSD-134 §2.8): what it shows of it, with a clock of the test's own. */
class StageDirectorTest {
    private class Told(people: Collection<String>, val firstPage: Int = 9) {
        val director = StageDirector().also { it.people(people) }
        var now = 0L
        val look get() = director.look.value

        /** [who] speaks for [ms], and the director looks as often as the call's page asks it to. */
        fun says(vararg who: String, ms: Long, pinned: String? = null) {
            val end = now + ms
            while (now < end) {
                now += 20
                who.forEach { director.heard(it, 2_000.0, now) }
                if (now % 200 == 0L) director.look(now, firstPage, pinned)
            }
        }

        fun silence(ms: Long, pinned: String? = null) = says(ms = ms, pinned = pinned)
    }

    @Test
    fun whoSpeaksIsMarkedAndThenHasTheLargePlace() {
        val call = Told(listOf("ada", "bea", "cem"))
        assertEquals(StageDirector.Look(order = listOf("ada", "bea", "cem")), call.look, "nobody has spoken")
        call.says("bea", ms = 400)
        assertEquals(setOf("bea"), call.look.speaking)
        assertNull(call.look.speaker, "a word is not the floor")
        call.says("bea", ms = 1_800)
        assertEquals("bea", call.look.speaker)
        call.silence(5_000)
        assertEquals(emptySet(), call.look.speaking, "the mark goes with the sound")
        assertEquals("bea", call.look.speaker, "and the large place stays with who had it")
        call.says("cem", ms = 2_000)
        assertEquals("cem", call.look.speaker)
    }

    /** Twelve people, nine on the first page: whoever takes the floor from further on comes to the first page, once. */
    @Test
    fun whoTakesTheFloorFromAFurtherPageComesToTheFirst() {
        val everyone = ('a'..'l').map { it.toString() }
        val call = Told(everyone)
        call.says("a", ms = 2_200)
        call.silence(3_000)
        call.says("k", ms = 2_200)
        val order = call.look.order
        assertTrue(order.indexOf("k") < 9, "k speaks and is on another page: $order")
        assertEquals(everyone.indexOf("k"), order.indexOf("i"), "the last tile of the page, silent till now, gave way: $order")
        assertEquals(everyone.toSet(), order.toSet(), "somebody was lost or drawn twice")
        assertEquals(everyone.size, order.size)
        assertEquals(everyone.filter { it != "k" && it != "i" }, order.filter { it != "k" && it != "i" }, "everybody else kept their place")
        call.says("k", ms = 5_000)
        assertEquals(order, call.look.order, "on the page now: nothing moves again")
    }

    @Test
    fun whoIsPickedIsNeverPutOnAFurtherPage() {
        val everyone = ('a'..'l').map { it.toString() }
        val call = Told(everyone)
        call.says("k", ms = 2_200, pinned = "i")
        assertEquals("i", call.look.order[8], "the person the reader picked was moved away: ${call.look.order}")
        assertTrue(call.look.order.indexOf("k") < 9)
    }

    @Test
    fun whoLeavesHasNoMarkAndNoPlace() {
        val call = Told(listOf("ada", "bea"))
        call.says("bea", ms = 2_200)
        call.director.people(listOf("ada"))
        call.director.look(call.now, 9, null)
        assertEquals(StageDirector.Look(order = listOf("ada")), call.look, "bea left while speaking")
        // And comes back silent: what was heard of the call before is not heard now.
        call.director.people(listOf("ada", "bea"))
        call.director.look(call.now + 20, 9, null)
        assertEquals(emptySet(), call.look.speaking)
        assertNull(call.look.speaker)
    }

    @Test
    fun aSoundFromSomebodyWhoIsNotInTheCallTakesNoPlace() {
        val call = Told(listOf("ada"))
        call.says("gone", ms = 3_000)
        assertNull(call.look.speaker)
        assertEquals(listOf("ada"), call.look.order)
    }

    @Test
    fun speakingWhileMutedIsSaidUntilSilentOrUnmuted() {
        val call = Told(listOf("ada"))
        fun speak(ms: Long, level: Double = 2_000.0, muted: Boolean = true) {
            val end = call.now + ms
            while (call.now < end) { call.now += 20; call.director.microphone(level, muted, call.now) }
        }
        speak(3_000, muted = false)
        assertFalse(call.look.talkingMuted, "not muted")
        speak(400)
        assertFalse(call.look.talkingMuted, "a cough")
        speak(600)
        assertTrue(call.look.talkingMuted)
        speak(1_000, level = 40.0)
        assertFalse(call.look.talkingMuted, "silent again")
        speak(1_000)
        assertTrue(call.look.talkingMuted, "and speaking again")
        call.director.microphone(0.0, false, call.now + 20)
        assertFalse(call.look.talkingMuted, "unmuted")
    }

    /** The page draws again when the look changes, and only then: a call where nothing happens costs nothing. */
    @Test
    fun aLookThatChangesNothingIsTheSameLook() {
        val call = Told(listOf("ada", "bea"))
        call.says("ada", ms = 2_200)
        val before = call.look
        call.director.people(listOf("bea", "ada"))
        call.director.microphone(2_000.0, false, call.now)
        assertSame(before, call.look)
    }
}
