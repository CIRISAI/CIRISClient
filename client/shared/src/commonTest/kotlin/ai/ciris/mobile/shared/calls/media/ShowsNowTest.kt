package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-134 §2.9: a listener whose sound is late says that it can show less, and later more again. */
class ShowsNowTest {
    private val best = listOf(Shows(H264, 2160), Shows(AV1, 720))

    /** Looks four times a second from [from] for [seconds]; what was said, and when. */
    private fun ShowsNow.watch(from: Long, seconds: Int, late: Long = 0): List<Pair<Long, List<Int?>>> =
        (from until from + seconds * 1_000L step 250).mapNotNull { at -> look(late, at)?.let { said -> at to said.map { it.maxHeight } } }

    @Test fun nothingIsSaidWhileAllIsWell() {
        assertEquals(emptyList(), ShowsNow { best }.watch(0, 600))
        assertEquals(emptyList(), ShowsNow { best }.watch(0, 60, late = ShowsNow.LATE_MS - 1))
    }

    @Test fun lateSoundIsSaidAtOnceAndThenEveryFiveSecondsAtMost() {
        assertEquals(
            listOf(0L to listOf(1080, 720), 5_000L to listOf(720, 720), 10_000L to listOf(480, 480)),
            ShowsNow { best }.watch(0, 60, late = 3_000), "and nothing under today's size",
        )
    }

    @Test fun whenItIsWellAgainItGoesUpSlowlyToTheWholeList() {
        val s = ShowsNow { best }
        s.watch(0, 6, late = 3_000) // 1080 at 0 s, 720 at 5 s, late until 5.75 s
        val said = s.watch(6_000, 120)
        assertEquals(listOf(listOf<Int?>(1080, 720), listOf<Int?>(2160, 720)), said.map { it.second })
        assertTrue(said[0].first - 5_750 in 30_000..30_250 && said[1].first - said[0].first in 30_000..30_250, "$said")
        assertEquals(best, s.list())
    }

    @Test fun aComputerThatHasToDrawTheOldWaySaysSoOnce() {
        var now = best
        val s = ShowsNow { now }
        assertEquals(emptyList(), s.watch(0, 5))
        now = listOf(Shows(H264, 1080), Shows(AV1, 720))
        assertEquals(listOf(5_000L to listOf<Int?>(1080, 720)), s.watch(5_000, 300), "and not that it can show more again")
    }

    @Test fun aDeviceThatNeverShowedMoreSaysNothingNew() {
        val small = ShowsNow { listOf(Shows(AV1, 720)) }
        assertNull(small.look(3_000, 0), "1080 is more than it ever said")
        assertNull(small.look(3_000, 250), "so is 720")
        assertEquals(listOf(Shows(AV1, 480)), small.look(3_000, 500))
        assertNull(ShowsNow { listOf(Shows(AV1, null)) }.look(3_000, 0), "a height nobody named stays unnamed")
    }

    /** Fifty pieces a second of [who]'s sound for [seconds], each [late] on its way and their clock [ahead] of ours. */
    private fun SoundLate.speak(who: String, from: Long, seconds: Int, late: (Long) -> Long, ahead: (Long) -> Long = { 0 }) {
        for (i in 0 until seconds * 50) { val taken = from + i * 20L; arrived(who, taken + ahead(taken), taken + late(taken)) }
    }

    @Test fun lateIsAgainstTheEarliestWhateverTheClocksSay() {
        for (ahead in listOf(0L, 7_200_000L, -86_400_000L)) {
            val s = SoundLate()
            s.speak("ada", 0, 10, late = { 40 }, ahead = { ahead })
            assertTrue(s.nowMs(10_000) < 20, "clock $ahead: ${s.nowMs(10_000)}")
            s.speak("ada", 10_000, 10, late = { 3_040 }, ahead = { ahead })
            assertTrue(s.nowMs(23_000) in 2_900..3_000, "clock $ahead: ${s.nowMs(23_000)}")
            s.speak("ada", 24_000, 5, late = { 40 }, ahead = { ahead })
            assertTrue(s.nowMs(29_000) < 20, "on time again: ${s.nowMs(29_000)}")
        }
    }

    @Test fun oneLatePieceIsNoLatenessAndSilenceIsNone() {
        val s = SoundLate()
        s.speak("ada", 0, 10, late = { if (it % 1_000 < 200) 900 else 40 })
        assertTrue(s.nowMs(10_000) < 20)
        assertEquals(0, s.nowMs(60_000), "nobody speaks")
        assertEquals(0, SoundLate().nowMs(0))
    }

    @Test fun twoClocksThatRunApartAreNotLateSound() {
        val s = SoundLate()
        // Their clock is slow by 100 millionths: after three hours by more than a second.
        for (hour in 0 until 3) s.speak("ada", hour * 3_600_000L, 3_600, late = { 40 }, ahead = { -it / 10_000 })
        assertTrue(s.nowMs(3 * 3_600_000L) < 50, "${s.nowMs(3 * 3_600_000L)}")
    }

    @Test fun theLatestVoiceCounts() {
        val s = SoundLate()
        s.speak("ada", 0, 5, late = { 40 }); s.speak("bo", 0, 5, late = { 40 })
        s.speak("ada", 5_000, 3, late = { 40 }); s.speak("bo", 5_000, 3, late = { 840 })
        assertTrue(s.nowMs(8_000) in 780..810, "${s.nowMs(8_000)}")
    }
}
