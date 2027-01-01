package ai.ciris.mobile.shared.sounds

import ai.ciris.mobile.shared.calls.RingPattern
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundsTest {
    private val rate = Sounds.SAMPLE_RATE

    private fun Sound.once(): ShortArray = samples(0, (rate.toLong() * lengthMs / 1000).toInt())

    @Test fun aCallsDefaultIsTodaysRingSampleForSample() {
        val ring = assertNotNull(Sounds.call(Sounds.DEFAULT))
        val cycle = rate * RingPattern.CYCLE_MS / 1000
        assertEquals(RingPattern.samples(0, cycle).toList(), ring.samples(0, cycle).toList())
        // A read may start anywhere, and it repeats.
        assertEquals(RingPattern.samples(cycle + 12_345L, 4_800).toList(), ring.samples(cycle + 12_345L, 4_800).toList())
        assertEquals(RingPattern.wav(cycle).toList(), ring.wav().toList(), "the file a player takes is the same too")
    }

    @Test fun everySoundIsHeardNeverTooLoudAndDoesNotClick() {
        for (sound in Sounds.calls + Sounds.messages) {
            val s = sound.once()
            assertTrue(s.any { abs(it.toInt()) > 1_000 }, "${sound.name}: something is heard")
            assertTrue(s.all { abs(it.toInt()) <= 9_000 }, "${sound.name}: no louder than about a quarter of full scale, the ring's own peak: ${s.maxOf { abs(it.toInt()) }}")
            assertTrue(abs(s.first().toInt()) < 200 && abs(s.last().toInt()) < 200, "${sound.name}: it begins and ends at rest: ${s.first()} ${s.last()}")
            // No step between two samples larger than a pure tone of its highest note could make: a click is such a step.
            val top = sound.tones.maxOf { t -> t.hz.maxOf { it.first } }
            val most = sound.tones.maxOf { t -> t.hz.sumOf { it.second } * t.peak } * 2 * kotlin.math.PI * top / rate * 3 + 250
            val step = s.toList().zipWithNext { a, b -> abs(b - a) }.max()
            assertTrue(step <= most, "${sound.name}: a step of $step between two samples, more than $most")
        }
    }

    @Test fun aRingRepeatsAndAMessagesSoundIsShortAndPlayedOnce() {
        for (ring in Sounds.calls) {
            assertTrue(ring.cycleMs in 3_000..6_000, "${ring.name}: a ring comes round again within six seconds")
            val cycle = rate * ring.cycleMs / 1000
            assertEquals(ring.samples(100, 500).toList(), ring.samples(cycle + 100L, 500).toList(), "${ring.name} repeats")
            val quiet = ring.samples(0, cycle).toList().takeLast(rate).all { it.toInt() == 0 }
            assertTrue(quiet, "${ring.name}: at least a second of quiet before it comes again")
        }
        for (sound in Sounds.messages) {
            assertEquals(0, sound.cycleMs, sound.name)
            assertTrue(sound.lengthMs <= 1_000, "${sound.name}: over within a second")
            assertTrue(sound.samples(rate * 2L, 1_000).all { it.toInt() == 0 }, "${sound.name}: quiet after its end")
        }
    }

    @Test fun theNamesAreOnesTheDeviceKeepsAndEachKindBeginsWithItsDefault() {
        for (kind in listOf(Sounds.calls, Sounds.messages)) {
            assertEquals(Sounds.DEFAULT, kind.first().name)
            assertEquals(kind.size, kind.map { it.name }.toSet().size, "no name twice")
            assertTrue(kind.all { Sounds.nameIsKept(it.name) && it.name != Sounds.NONE }, "${kind.map { it.name }}")
        }
        assertFalse(Sounds.nameIsKept("Bell") || Sounds.nameIsKept("") || Sounds.nameIsKept("a".repeat(65)) || Sounds.nameIsKept("my sound"))
    }

    @Test fun anUnknownNamePlaysTheDefaultAndNoneIsNoSound() {
        assertEquals("bell", Sounds.call("bell")?.name)
        assertEquals(Sounds.DEFAULT, Sounds.call("from-a-newer-app")?.name)
        assertEquals(Sounds.DEFAULT, Sounds.call(null)?.name)
        assertEquals(Sounds.DEFAULT, Sounds.message("bell")?.name, "a ring's name is not a message's")
        assertNull(Sounds.call(Sounds.NONE)); assertNull(Sounds.message(Sounds.NONE))
    }

    /** A phone's system plays a file: its head has to say what it holds. */
    @Test fun aSoundAsAFileSaysWhatItHolds() {
        val chime = Sounds.messages.first { it.name == "chime" }
        val wav = chime.wav()
        val count = rate * chime.lengthMs / 1000
        fun le(at: Int, n: Int) = (0 until n).fold(0) { v, i -> v or ((wav[at + i].toInt() and 0xFF) shl (8 * i)) }
        assertEquals("RIFF", wav.decodeToString(0, 4)); assertEquals("WAVE", wav.decodeToString(8, 12))
        assertEquals(44 + count * 2, wav.size)
        assertEquals(1, le(22, 2), "mono"); assertEquals(rate, le(24, 4)); assertEquals(16, le(34, 2)); assertEquals(count * 2, le(40, 4))
    }
}
