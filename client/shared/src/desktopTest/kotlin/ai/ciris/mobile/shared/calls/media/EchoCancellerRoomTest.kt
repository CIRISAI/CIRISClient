package ai.ciris.mobile.shared.calls.media

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Is the desktop echo canceller really working? Nobody has put a microphone in
 * front of a loudspeaker for it, so this is the strongest check there is
 * without a person: a call's worth of far-end speech played into a simulated
 * room and heard back, and the figure asserted is the one a person would read
 * in the log, the `[echo]` line's `reduction`.
 *
 * The room is harder than [EchoCancellerTest]'s. It has a loudspeaker that
 * distorts (a soft clip, as a small one does at speech peaks), a reverberant
 * tail of six hundred reflections that takes 350 ms to die away (longer than the
 * filter, which is 250 ms), room noise at -55 dBFS, and the two sound lines run
 * as the real ones do: the speaker written in 20 ms frames by a writer that is
 * sometimes late, the microphone read in 20 ms frames, each on its own clock.
 *
 * What it cannot show: a real loudspeaker's distortion and a real room. Those
 * need the device; `DesktopAudioLoopbackTest` is the real-line half and runs
 * where a virtual sound device exists.
 */
class EchoCancellerRoomTest {
    private val rate = CallAudioFormat.SAMPLE_RATE
    private val frame = CallAudioFormat.FRAME_SAMPLES

    private fun rms(dbfs: Double) = 32768 * 10.0.pow(dbfs / 20)

    /** A loudspeaker and a room: soft clip, direct path, then a decaying tail of reflections. */
    private class Room(rate: Int, gain: Double, rt60Ms: Int, seed: Int) {
        private val taps: IntArray
        private val gains: DoubleArray

        init {
            val rnd = Random(seed)
            val t = ArrayList<Int>()
            val g = ArrayList<Double>()
            t += 0; g += gain
            val tail = rt60Ms * rate / 1000
            repeat(600) {
                val after = rnd.nextInt(rate / 1000, tail)
                t += after
                // -60 dB at rt60: amplitude exp(-6.9 t / rt60). The tail holds about as much energy as the direct path.
                g += gain * 0.12 * exp(-6.9 * after / tail) * (if (rnd.nextBoolean()) 1 else -1)
            }
            taps = t.toIntArray()
            gains = g.toDoubleArray()
        }

        fun apply(x: DoubleArray): DoubleArray {
            // The loudspeaker: full scale in, about 76% out; speech peaks lose a few percent.
            val driven = DoubleArray(x.size) { 32768 * tanh(x[it] / 32768) }
            val y = DoubleArray(x.size)
            for (j in taps.indices) {
                val d = taps[j]
                val g = gains[j]
                for (i in d until x.size) y[i] += g * driven[i - d]
            }
            return y
        }
    }

    private fun noise(size: Int, dbfs: Double, seed: Int): DoubleArray {
        val rnd = Random(seed)
        val a = rms(dbfs) * sqrt(3.0)
        return DoubleArray(size) { rnd.nextDouble(-a, a) }
    }

    /** [x] read at a fractional index, by a four-point cubic. */
    private fun at(x: DoubleArray, pos: Double): Double {
        val i = floor(pos).toInt()
        if (i < 1 || i + 2 >= x.size) return 0.0
        val f = pos - i
        val a = x[i - 1]; val b = x[i]; val c = x[i + 1]; val d = x[i + 2]
        return b + 0.5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)))
    }

    private class Result(val lines: List<String>, val mic: DoubleArray, val out: DoubleArray, val aec: EchoCanceller) {
        /** The `[echo]` line's reduction for each ten seconds of capture, as printed. */
        val reductions: List<Double> = lines.filter { it.startsWith("[echo] ") }.map {
            Regex("""reduction=(-?[\d.]+)dB""").find(it)?.groupValues?.get(1)?.toDouble() ?: Double.NaN
        }
        val noiseLines: List<String> = lines.filter { it.startsWith("[noise] ") }
    }

    /**
     * Plays [far] and returns what the canceller made of what the microphone heard.
     *
     * [air] is what reaches the microphone's diaphragm, by the SPEAKER's sample
     * clock (the room's answer to the loudspeaker, plus anyone talking, plus
     * noise). The speaker plays a sample [playMs] after it is written; the
     * microphone hands over a sample [captureMs] after it is heard, and runs
     * [micPpm] parts in a million fast. The microphone starts [micLeadMs] before
     * the speaker's first frame.
     */
    private fun call(
        far: DoubleArray,
        near: DoubleArray,
        room: Room,
        playMs: Int,
        captureMs: Int,
        micPpm: Double = 0.0,
        micLeadMs: Int = 0,
        noiseDbfs: Double = -55.0,
        seed: Int = 1,
        aec: EchoCanceller = EchoCanceller(),
    ): Result {
        // A sample cannot be played before it is written, and the writer here is up to a frame late.
        require(playMs >= CallAudioFormat.FRAME_MS) { "a speaker line holds at least the frame its writer may be late by" }
        val lines = mutableListOf<String>()
        aec.report = { lines += it }
        val play = playMs * rate / 1000
        val lead = micLeadMs * rate / 1000
        // On the speaker's clock, with the lead as silence before the first written frame.
        val played = DoubleArray(far.size + lead) { val i = it - lead - play; if (i >= 0) far[i] else 0.0 }
        val echo = room.apply(played)
        val floor = noise(played.size, noiseDbfs, seed + 100)
        val air = DoubleArray(played.size) { echo[it] + floor[it] + (if (it >= lead && it - lead < near.size) near[it - lead] else 0.0) }
        val ratio = 1.0 + micPpm * 1e-6 // microphone samples per speaker sample
        val micTotal = ((air.size - 4) * ratio).toInt() / frame * frame
        val mic = DoubleArray(micTotal) { at(air, it / ratio) }
        val out = DoubleArray(micTotal)
        val capture = captureMs * rate / 1000
        val rnd = Random(seed)
        var written = 0
        var read = 0
        val ticks = played.size / frame
        for (s in 0 until ticks) {
            // Speaker time is (s + 1) frames. The writer: usually on time, one time in eight late, then it catches up.
            val due = s + 1 - lead / frame
            if (rnd.nextInt(8) != 0) {
                while (written < due && (written + 1) * frame <= far.size) {
                    val o = written * frame
                    aec.farEnd(ShortArray(frame) { far[o + it].toInt().coerceIn(-32768, 32767).toShort() })
                    written++
                }
            }
            // Microphone frames whose last sample has been heard and handed over by now.
            val heard = ((s + 1) * frame - capture) * ratio
            while ((read + 1) * frame <= heard && (read + 1) * frame <= micTotal) {
                val o = read * frame
                val cleaned = aec.capture(ShortArray(frame) { mic[o + it].toInt().coerceIn(-32768, 32767).toShort() })
                for (i in 0 until frame) out[o + i] = cleaned[i].toDouble()
                read++
            }
        }
        return Result(lines, mic, out, aec)
    }

    private fun f1(v: Double) = "%.1f".format(v)

    private fun energy(x: DoubleArray, from: Double, to: Double, shift: Int = 0): Double {
        var s = 0.0
        val b = minOf((to * rate).toInt(), x.size - shift)
        for (i in (from * rate).toInt() until b) s += x[i + shift] * x[i + shift]
        return s
    }

    private val silent = DoubleArray(0)
    private fun far(seconds: Double, seed: Int = 3) = TestVoice.voice(seconds, seed = seed, pitchHz = 125.0, level = -20.0)

    /**
     * The whole path from 60 ms to 900 ms: the least two Java Sound lines can be
     * (the speaker sink keeps 40 ms queued, the microphone hands over 20 ms
     * frames), the common 120 to 300 ms, and the half second and more of a
     * Bluetooth speaker or a television. After the first ten
     * seconds the log line reads at least 20 dB (23 to 29 measured).
     *
     * 700 and 900 ms are the fix: the delay search stopped at 600 ms, and past it
     * the canceller took off 0.2 dB (`EchoDelayEstimator(maxLag = 60)` is that
     * canceller, and the last assertion here runs it).
     */
    @Test fun theLogLineShowsTheEchoGoneAtEveryDelay() {
        val voice = far(21.0)
        for ((play, capture) in listOf(40 to 20, 80 to 40, 220 to 80, 460 to 90, 600 to 100, 800 to 100)) {
            val total = play + capture
            val r = call(voice, silent, Room(rate, 0.5, 350, 7), play, capture)
            val measured = r.aec.measuredDelayMs
            println("[room] path $total ms: [echo] reduction ${r.reductions} dB per ten seconds; delay measured $measured ms; last line: ${r.lines.last { it.startsWith("[echo]") }}")
            assertNotNull(measured, "a delay is measured at $total ms")
            // The writer's and reader's frames add up to a frame and a half to the path as the canceller sees it.
            assertTrue(measured - total in -10..40, "the $total ms path is measured as $measured ms")
            assertTrue(r.reductions[1] >= 20.0, "at $total ms the second ten seconds read at least 20 dB: ${r.reductions}")
        }
        val before = call(voice, silent, Room(rate, 0.5, 350, 7), 600, 100, aec = EchoCanceller(250, 100, 50, true, true, delaySearchMs = 600))
        println("[room] path 700 ms with the search stopped at 600 ms, as it was: ${before.reductions} dB; delay measured ${before.aec.measuredDelayMs} ms")
        assertTrue(before.reductions[1] < 3.0, "which is what the 600 ms search could not do: ${before.reductions}")
    }

    /**
     * A USB microphone and the laptop's own speakers are two crystals. At 100
     * parts in a million the echo arrives 4.8 samples later every second, and a
     * canceller that assumes one clock follows it badly: 12.6 dB, against 29 on
     * one clock. With the reference read at the measured rate it is back over 25.
     */
    @Test fun twoClocksAreFollowed() {
        val voice = far(31.0)
        for (ppm in listOf(-200.0, -100.0, -50.0, 20.0, 100.0)) {
            val r = call(voice, silent, Room(rate, 0.5, 350, 7), 80, 40, micPpm = ppm)
            val (applied, _) = r.aec.driftPpm
            println("[room] microphone clock ${ppm.toInt()} ppm fast: [echo] reduction ${r.reductions} dB; correcting ${"%.1f".format(applied)} ppm; last line: ${r.lines.last { it.startsWith("[echo]") }}")
            // The reference is read slower when the microphone's clock is the fast one.
            assertTrue(abs(applied + ppm) <= 3.0, "the difference is measured within 3 ppm: ${-applied} for $ppm")
            assertTrue(r.reductions[2] >= 24.0, "and the third ten seconds read at least 24 dB at $ppm ppm: ${r.reductions}")
        }
        val uncorrected = call(voice, silent, Room(rate, 0.5, 350, 7), 80, 40, micPpm = 100.0, aec = EchoCanceller(250, 100, 50, true, false))
        println("[room] microphone clock 100 ppm fast, not corrected, as it was: ${uncorrected.reductions} dB")
        assertTrue(uncorrected.reductions[2] < 16.0, "which is what one assumed clock could not do: ${uncorrected.reductions}")
    }

    /** Two lines on one card have one clock. Nothing is corrected, and the reference is read sample for sample as before. */
    @Test fun oneClockIsLeftAlone() {
        val voice = far(31.0)
        for (ppm in listOf(0.0, 3.0)) {
            val r = call(voice, silent, Room(rate, 0.5, 350, 7), 80, 40, micPpm = ppm)
            val (applied, estimate) = r.aec.driftPpm
            println("[room] microphone clock ${ppm.toInt()} ppm fast: [echo] reduction ${r.reductions} dB; estimate ${"%.2f".format(estimate)} ppm, correcting ${"%.1f".format(applied)}")
            assertTrue(applied == 0.0, "nothing is corrected at $ppm ppm: $applied")
            assertTrue(r.reductions[2] >= 24.0, "and the echo is gone: ${r.reductions}")
        }
        // A loudspeaker that is moved is a new room, not a new clock.
        val voice2 = far(31.0, seed = 9)
        val a = Room(rate, 0.5, 350, 7)
        val b = Room(rate, 0.4, 250, 8)
        val lines = mutableListOf<String>()
        val aec = EchoCanceller().also { it.report = { l -> lines += l } }
        val play = 80 * rate / 1000
        val played = DoubleArray(voice2.size) { if (it >= play) voice2[it - play] else 0.0 }
        val ea = a.apply(played)
        val eb = b.apply(DoubleArray(played.size) { if (it >= 96) played[it - 96] else 0.0 }) // 2 ms further away too
        val floor = noise(played.size, -55.0, 5)
        var worst = 0.0
        for (f in 0 until played.size / frame) {
            val o = f * frame
            aec.farEnd(ShortArray(frame) { voice2[o + it].toInt().coerceIn(-32768, 32767).toShort() })
            if (f >= 2) {
                val m = (f - 2) * frame
                aec.capture(ShortArray(frame) { ((if (m + it < 15 * rate) ea[m + it] else eb[m + it]) + floor[m + it]).toInt().coerceIn(-32768, 32767).toShort() })
            }
            worst = maxOf(worst, abs(aec.driftPpm.first))
        }
        val reductions = lines.filter { it.startsWith("[echo]") }.map { Regex("""reduction=(-?[\d.]+)dB""").find(it)!!.groupValues[1].toDouble() }
        println("[room] loudspeaker moved at 15 s: [echo] reduction $reductions dB; most drift ever corrected ${"%.1f".format(worst)} ppm")
        assertTrue(worst == 0.0, "a moved loudspeaker is never taken for a clock difference: $worst ppm")
        assertTrue(reductions[2] >= 20.0, "and it is learned again: $reductions")
    }

    /**
     * The person at this end talks through the far end's voice. The log line then
     * reads low, as it should (most of what the microphone hears is being kept),
     * so here the measure is the near end itself.
     */
    @Test fun thePersonHereIsKeptWhileTheFarEndTalks() {
        val voice = far(31.0).also { for (i in 25 * rate until it.size) it[i] = 0.0 }
        // 0-10 s the far end alone, 10-20 s both, 20-25 s the far end alone, 25-30 s nobody.
        val near = TestVoice.voice(31.0, seed = 22, pitchHz = 210.0, level = -24.0).also {
            for (i in it.indices) if (i < 10 * rate || i >= 20 * rate) it[i] = 0.0
        }
        val r = call(voice, near, Room(rate, 0.5, 350, 7), 80, 40)
        val lag = AEC_BLOCK
        var dot = 0.0; var nn = 0.0; var oo = 0.0
        for (i in 11 * rate until 20 * rate) { val o = r.out[i + lag]; dot += o * near[i]; nn += near[i] * near[i]; oo += o * o }
        val kept = dot / nn
        val corr = dot / sqrt(nn * oo)
        println(
            "[room] both talking 10-20 s: the person here kept at ${"%.2f".format(kept)} of their amplitude, correlation ${"%.3f".format(corr)}; " +
                "[echo] reduction ${r.reductions} dB (far end alone, both, far end alone then nobody)",
        )
        assertTrue(kept in 0.7..1.1, "the person here keeps at least 70% of their amplitude: $kept")
        assertTrue(corr >= 0.85, "and what is sent is mostly them: $corr")
        assertTrue(r.reductions[0] >= 15.0, "with the echo already going in the first ten seconds: ${r.reductions}")

        // When the far end stops, the room's noise must not come back up: it is turned
        // down by the noise gain whether or not the echo gain was also at work.
        val whileFar = 10 * log10(energy(r.out, 22.0, 24.5, lag) / (2.5 * rate)) - 20 * log10(32768.0)
        val justAfter = 10 * log10(energy(r.out, 25.3, 26.3, lag) / (1.0 * rate)) - 20 * log10(32768.0)
        val later = 10 * log10(energy(r.out, 28.0, 29.5, lag) / (1.5 * rate)) - 20 * log10(32768.0)
        println("[room] sent level, room noise at -55 dBFS: ${f1(whileFar)} dBFS while the far end talks, ${f1(justAfter)} in the second after it stops, ${f1(later)} three seconds on; ${r.noiseLines.last()}")
        assertTrue(abs(justAfter - later) <= 2.0, "the noise does not come back when the far end stops: $justAfter then $later dBFS")
        assertTrue(later <= -65.0, "and it is sent well under its -55 dBFS: $later")
        // The [noise] line reads the room, not what is left of the far end: only blocks with the speaker quiet count.
        val floor = Regex("""floor=(-?[\d.]+)dBFS""").find(r.noiseLines.last())?.groupValues?.get(1)?.toDouble()
        assertTrue(floor != null && abs(floor - -55.0) <= 2.0, "the [noise] line reads the room's -55 dBFS: ${r.noiseLines.last()}")
    }

    /**
     * The microphone opens when the call starts and the speaker with the first
     * sound from somebody else, seconds or minutes later.
     */
    @Test fun aSpeakerThatStartsLateIsStillCancelled() {
        val voice = far(31.0)
        for (lead in listOf(1_000, 12_000)) {
            val r = call(voice, silent, Room(rate, 0.5, 350, 7), 80, 40, micLeadMs = lead)
            println("[room] microphone $lead ms before the speaker's first frame: [echo] reduction ${r.reductions} dB; delay measured ${r.aec.measuredDelayMs} ms")
            assertTrue(r.reductions.takeLast(2).all { it >= 22.0 }, "the last twenty seconds read at least 22 dB with a $lead ms lead: ${r.reductions}")
        }
    }

    /** The rooms at the edges: an echo barely over the noise, a loud one, and a hall that rings for most of a second. */
    @Test fun quietLoudAndReverberantRooms() {
        val voice = far(21.0)
        for ((name, room, least) in listOf(
            // -40 dBFS of echo over -55 dBFS of noise: 15 dB is all of it.
            Triple("an echo 15 dB over the noise", Room(rate, 0.1, 350, 7), 12.0),
            Triple("an echo louder than the far end was sent", Room(rate, 2.0, 350, 7), 20.0),
            Triple("a room that rings 900 ms, the filter 250", Room(rate, 0.5, 900, 7), 15.0),
        )) {
            val r = call(voice, silent, room, 80, 40)
            println("[room] $name: [echo] reduction ${r.reductions} dB")
            assertTrue(r.reductions[1] >= least, "$name: at least $least dB in the second ten seconds: ${r.reductions}")
        }
    }
}
