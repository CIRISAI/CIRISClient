package ai.ciris.mobile.shared.calls.media

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop noise suppressor, measured where a call runs it: through
 * [EchoCanceller.capture], the microphone's path, with the speaker silent.
 *
 * Every test runs the same signal with the suppressor off as well, so a number
 * here is what the suppressor did and not what the path does anyway.
 *
 * The numbers asserted, and why these:
 *  - steady noise alone: at least 12 dB quieter. The gain's floor is -15 dB
 *    ([NoiseSuppressor.FLOOR]); 12 leaves 3 dB for the bins the estimate lets through.
 *  - speech in noise: its amplitude kept within 10% and its level within 1 dB,
 *    at 25 dB and at 15 dB signal to noise, while the noise in the pauses is at
 *    least 10 dB quieter. Within 10% because a Wiener gain takes a bin down by
 *    the share of it that is noise: at 15 dB that is a few percent, and a
 *    suppressor that kept all of it would be keeping the noise.
 *  - speech in noise 5 dB below it: stated, not hidden. The voice keeps at
 *    least half its amplitude (measured 0.58) and what is sent is thinner.
 *  - a noise that came on (20 dB up): at least 10 dB quieter again within 3 s
 *    (measured 2.0; the estimate's floor looks back one to two seconds).
 *  - cost: under 2 ms of processor a 10 ms block for the whole path, measured
 *    figure printed.
 */
class NoiseSuppressorTest {
    private val rate = CallAudioFormat.SAMPLE_RATE
    private val frame = CallAudioFormat.FRAME_SAMPLES
    private val lag = AEC_BLOCK

    private fun rms(dbfs: Double) = 32768 * 10.0.pow(dbfs / 20)

    private fun white(size: Int, dbfs: Double, seed: Int): DoubleArray {
        val rnd = Random(seed)
        val a = rms(dbfs) * sqrt(3.0)
        return DoubleArray(size) { rnd.nextDouble(-a, a) }
    }

    /** A fan and a mains hum: low-passed noise with 120 Hz and its harmonics, at [dbfs] overall. */
    private fun fan(size: Int, dbfs: Double, seed: Int): DoubleArray {
        val rnd = Random(seed)
        var lp = 0.0
        val x = DoubleArray(size) {
            lp = 0.97 * lp + 0.03 * rnd.nextDouble(-1.0, 1.0)
            val t = it.toDouble() / rate
            lp + 0.004 * sin(2 * PI * 120 * t) + 0.002 * sin(2 * PI * 240 * t) + 0.001 * sin(2 * PI * 360 * t) + 0.01 * rnd.nextDouble(-1.0, 1.0)
        }
        val r = sqrt(x.sumOf { it * it } / size)
        val target = rms(dbfs)
        for (i in x.indices) x[i] = x[i] / r * target
        return x
    }

    private fun run(mic: DoubleArray, suppress: Boolean, aec: EchoCanceller = EchoCanceller(250, 100, 50, suppress)): DoubleArray {
        val out = DoubleArray(mic.size)
        for (f in 0 until mic.size / frame) {
            val o = f * frame
            val cleaned = aec.capture(ShortArray(frame) { mic[o + it].roundToShort() })
            for (i in 0 until frame) out[o + i] = cleaned[i].toDouble()
        }
        return out
    }

    private fun Double.roundToShort() = Math.round(this).toInt().coerceIn(-32768, 32767).toShort()

    private fun energy(x: DoubleArray, from: Double, to: Double, shift: Int = 0): Double {
        var s = 0.0
        val b = minOf((to * rate).toInt(), x.size - shift)
        for (i in (from * rate).toInt() until b) s += x[i + shift] * x[i + shift]
        return s
    }

    private fun db(num: Double, den: Double) = 10 * log10(num / den)
    private fun f1(v: Double) = "%.1f".format(v)

    @Test fun steadyNoiseAloneFalls() {
        for ((name, noise) in listOf("white -50 dBFS" to white(8 * rate, -50.0, 1), "fan and hum -45 dBFS" to fan(8 * rate, -45.0, 2), "white -30 dBFS" to white(8 * rate, -30.0, 3))) {
            val off = run(noise, suppress = false)
            val on = run(noise, suppress = true)
            val took = db(energy(noise, 3.0, 8.0), energy(on, 3.0, 8.0, lag))
            val without = db(energy(noise, 3.0, 8.0), energy(off, 3.0, 8.0, lag))
            val first = db(energy(noise, 0.5, 1.0), energy(on, 0.5, 1.0, lag))
            println("[ns] steady noise, $name: ${f1(took)} dB quieter over 3-8 s (${f1(without)} dB with the suppressor off); ${f1(first)} dB over 0.5-1 s")
            assertTrue(abs(without) < 0.5, "with the suppressor off the path changes nothing: ${f1(without)} dB ($name)")
            assertTrue(took >= 12.0, "steady noise is at least 12 dB quieter once it is learned: ${f1(took)} dB ($name)")
            assertTrue(took <= NoiseSuppressor.FLOOR_DB + 0.5, "and never more than the floor allows: ${f1(took)} dB ($name)")
            assertTrue(first >= 10.0, "and at least 10 dB within the first second: ${f1(first)} dB ($name)")
        }
    }

    /** What a speech-in-noise run measured. */
    private class Kept(val amplitude: Double, val levelDb: Double, val pauseDb: Double, val correlation: Double)

    /**
     * [voice] is the clean speech and [noise] what the room adds. Speech is "on"
     * where the clean signal is, and a pause where it has been silent for 60 ms
     * and stays silent 20 ms more (the transform's reach and the gain's release).
     */
    private fun speechInNoise(voice: DoubleArray, noise: DoubleArray, suppress: Boolean, from: Double = 2.0): Kept {
        val mic = DoubleArray(voice.size) { voice[it] + noise[it] }
        val out = run(mic, suppress)
        // The clean signal's envelope over 5 ms, to tell speech from pause.
        val win = rate / 200
        val quiet = BooleanArray(voice.size)
        var acc = 0.0
        val peak = voice.maxOf { abs(it) }
        for (i in voice.indices) {
            acc += abs(voice[i])
            if (i >= win) acc -= abs(voice[i - win])
            quiet[i] = acc / win < peak * 1e-4
        }
        val before = rate * 60 / 1000
        val after = rate * 20 / 1000
        var quietRun = 0
        val pause = BooleanArray(voice.size)
        for (i in voice.indices) {
            quietRun = if (quiet[i]) quietRun + 1 else 0
            if (quietRun > before + after) pause[i - after] = true
        }
        var dot = 0.0; var vv = 0.0; var oo = 0.0; var mm = 0.0; var pn = 0.0; var po = 0.0
        for (i in (from * rate).toInt() until voice.size - lag) {
            val o = out[i + lag]
            if (!quiet[i]) { dot += o * voice[i]; vv += voice[i] * voice[i]; oo += o * o; mm += mic[i] * mic[i] }
            if (pause[i]) { pn += noise[i] * noise[i]; po += o * o }
        }
        return Kept(dot / vv, db(oo, mm), db(pn, po.coerceAtLeast(1e-9)), dot / sqrt(vv * oo))
    }

    @Test fun speechThroughNoiseKeepsItsLevelAndThePausesGoQuiet() {
        val voice = TestVoice.voice(12.0, seed = 5, pitchHz = 130.0, level = -20.0)
        for ((name, noise) in listOf(
            "white, 25 dB below the voice" to white(voice.size, -45.0, 7),
            "fan and hum, 25 dB below" to fan(voice.size, -45.0, 8),
            "white, 15 dB below" to white(voice.size, -35.0, 9),
            "fan and hum, 15 dB below" to fan(voice.size, -35.0, 10),
        )) {
            val off = speechInNoise(voice, noise, suppress = false)
            val on = speechInNoise(voice, noise, suppress = true)
            println(
                "[ns] speech in noise ($name): amplitude kept ${"%.3f".format(on.amplitude)} (off ${"%.3f".format(off.amplitude)}), " +
                    "level ${f1(on.levelDb)} dB (off ${f1(off.levelDb)}), correlation ${"%.3f".format(on.correlation)} (off ${"%.3f".format(off.correlation)}), " +
                    "pauses ${f1(on.pauseDb)} dB quieter (off ${f1(off.pauseDb)})",
            )
            assertTrue(on.amplitude in 0.90..1.05, "the voice keeps its amplitude within 10%: ${on.amplitude} ($name)")
            assertTrue(abs(on.levelDb) <= 1.0, "and its level within 1 dB: ${on.levelDb} ($name)")
            assertTrue(on.correlation >= off.correlation - 0.005, "what is sent is as much the voice as before, to 0.005: ${on.correlation} against ${off.correlation} ($name)")
            assertTrue(on.pauseDb >= 10.0, "the noise between words is at least 10 dB quieter: ${on.pauseDb} ($name)")
            assertTrue(abs(off.pauseDb) < 0.5, "which the suppressor did, not the path: ${off.pauseDb} with it off ($name)")
        }
    }

    /** The limit, measured: a low rumble only 5 dB below the voice. The voice is thinner, and still there. */
    @Test fun inNoiseNearlyAsLoudAsTheVoiceTheVoiceIsThinnerButThere() {
        val voice = TestVoice.voice(12.0, seed = 5, pitchHz = 130.0, level = -20.0)
        val noise = fan(voice.size, -25.0, 11)
        val off = speechInNoise(voice, noise, suppress = false)
        val on = speechInNoise(voice, noise, suppress = true)
        println(
            "[ns] speech in noise (fan and hum, 5 dB below): amplitude kept ${"%.3f".format(on.amplitude)}, level ${f1(on.levelDb)} dB, " +
                "correlation ${"%.3f".format(on.correlation)} (off ${"%.3f".format(off.correlation)}), pauses ${f1(on.pauseDb)} dB quieter",
        )
        assertTrue(on.amplitude >= 0.5, "the voice keeps at least half its amplitude: ${on.amplitude}")
        assertTrue(on.correlation >= off.correlation - 0.03, "and what is sent is the voice about as much as before: ${on.correlation} against ${off.correlation}")
        assertTrue(on.pauseDb >= 10.0, "with the noise between words at least 10 dB quieter: ${on.pauseDb}")
    }

    /**
     * A real voice, where this machine can make one without a person: macOS `say`
     * writes speech to a file. Nothing is committed; on another machine the test
     * says it did not run.
     */
    @Test fun aSynthesisedVoiceThroughNoiseKeepsItsLevel() {
        val voice = sayVoice() ?: run { println("[ns] a synthesised voice: not run, this machine has no `say`"); return }
        for ((name, noise) in listOf("fan and hum, 25 dB below" to fan(voice.size, -45.0, 12), "white, 15 dB below" to white(voice.size, -35.0, 13))) {
            val off = speechInNoise(voice, noise, suppress = false)
            val on = speechInNoise(voice, noise, suppress = true)
            println(
                "[ns] a synthesised voice, ${"%.1f".format(voice.size.toDouble() / rate)} s ($name): amplitude kept ${"%.3f".format(on.amplitude)}, " +
                    "level ${f1(on.levelDb)} dB, correlation ${"%.3f".format(on.correlation)} (off ${"%.3f".format(off.correlation)}), pauses ${f1(on.pauseDb)} dB quieter",
            )
            assertTrue(on.amplitude in 0.90..1.05, "the voice keeps its amplitude within 10%: ${on.amplitude} ($name)")
            assertTrue(abs(on.levelDb) <= 1.0, "and its level within 1 dB: ${on.levelDb} ($name)")
            assertTrue(on.pauseDb >= 10.0, "the noise between words is at least 10 dB quieter: ${on.pauseDb} ($name)")
        }
    }

    /** About fifteen seconds of `say`, scaled so its loud parts sit at -20 dBFS; null where there is no `say`. */
    private fun sayVoice(): DoubleArray? {
        if (!File("/usr/bin/say").canExecute()) return null
        val out = File.createTempFile("ciris-ns-voice", ".wav")
        try {
            val text = "The quick brown fox jumps over the lazy dog. She sells sea shells by the sea shore. " +
                "Please call Stella, and ask her to bring these things with her from the store. Six spoons of fresh snow peas, five thick slabs of blue cheese."
            val p = ProcessBuilder("/usr/bin/say", "-o", out.path, "--data-format=LEI16@48000", text).redirectErrorStream(true).start()
            if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) return null
            val bytes = out.readBytes()
            val data = (0 until bytes.size - 8).firstOrNull { bytes[it] == 'd'.code.toByte() && bytes[it + 1] == 'a'.code.toByte() && bytes[it + 2] == 't'.code.toByte() && bytes[it + 3] == 'a'.code.toByte() } ?: return null
            val pcm = pcmOf(bytes.copyOfRange(data + 8, bytes.size - (bytes.size - data) % 2))
            if (pcm.size < rate * 3) return null
            // Two seconds of room first, as a call has before anyone speaks.
            val x = DoubleArray(2 * rate + pcm.size) { if (it < 2 * rate) 0.0 else pcm[it - 2 * rate].toDouble() }
            val loud = x.filter { abs(it) > 300 }
            val r = sqrt(loud.sumOf { it * it } / loud.size.coerceAtLeast(1))
            val target = rms(-20.0)
            for (i in x.indices) x[i] = x[i] / r * target
            return x
        } catch (e: Exception) {
            return null
        } finally {
            out.delete()
        }
    }

    @Test fun silenceStaysSilence() {
        val aec = EchoCanceller()
        repeat(600) {
            val out = aec.capture(ShortArray(frame))
            assertTrue(out.all { it.toInt() == 0 }, "silence in, silence out")
        }
        // And a microphone that goes digitally silent after noise (a hardware mute) is silent at once.
        val noise = white(2 * rate, -40.0, 4)
        run(noise, suppress = true, aec = aec)
        aec.capture(ShortArray(frame)) // the transform's 10 ms of overlap
        repeat(100) { assertTrue(aec.capture(ShortArray(frame)).all { it.toInt() == 0 }, "silence after noise") }
    }

    @Test fun aNoiseThatComesOnIsLearnedWithinThreeSeconds() {
        // Five seconds at -60 dBFS, then a fan comes on: 20 dB louder.
        val quiet = white(5 * rate, -60.0, 21)
        val loud = white(8 * rate, -40.0, 22)
        val mic = quiet + loud
        val out = run(mic, suppress = true)
        val perHalf = (0 until 16).map { h -> val a = 5.0 + h * 0.5; db(energy(mic, a, a + 0.5), energy(out, a, a + 0.5, lag)) }
        val relearned = perHalf.indexOfFirst { it >= 10.0 }.let { if (it < 0) null else (it + 1) * 0.5 }
        val after = db(energy(mic, 8.0, 10.0), energy(out, 8.0, 10.0, lag))
        println("[ns] noise 20 dB up at 5 s: dB quieter per half second after it ${perHalf.map { f1(it) }}; 10 dB again within ${relearned ?: "never"} s")
        assertTrue(relearned != null && relearned <= 3.0, "a noise that came on is at least 10 dB quieter again within 3 s: ${relearned ?: "never"}; per half second ${perHalf.map { f1(it) }}")
        assertTrue(after >= 12.0, "and stays so: ${f1(after)} dB over the two seconds after that")

        // And one that goes away: nothing to relearn, the quiet is sent quiet at once.
        val mic2 = white(5 * rate, -40.0, 23) + white(4 * rate, -60.0, 24)
        val out2 = run(mic2, suppress = true)
        val down = db(energy(mic2, 5.2, 6.0), energy(out2, 5.2, 6.0, lag))
        val settled = db(energy(mic2, 7.0, 9.0), energy(out2, 7.0, 9.0, lag))
        println("[ns] noise 20 dB down at 5 s: ${f1(down)} dB quieter over the next 0.8 s, ${f1(settled)} dB two seconds on")
        assertTrue(down >= 10.0, "a noise that stops leaves the quiet at least 10 dB quieter still: ${f1(down)} dB")
    }

    /**
     * "Musical noise" is single bins opening for single blocks. In steady noise,
     * once learned, the gain should sit at its floor nearly everywhere: here
     * under one bin-block in a hundred is more than 6 dB above it. A plain
     * spectral subtraction (the gain from this block's power alone) fails this
     * by a wide margin: about one in eight.
     */
    @Test fun noBinsFlickerOpenInSteadyNoise() {
        val noise = white(8 * rate, -45.0, 31)
        val aec = EchoCanceller()
        var open = 0
        var cells = 0
        val limit = NoiseSuppressor.FLOOR * 2 // 6 dB above the floor
        for (f in 0 until noise.size / frame) {
            val o = f * frame
            aec.capture(ShortArray(frame) { noise[o + it].roundToShort() })
            if (f * frame < 3 * rate) continue
            for (k in 2..400) { // 100 Hz to 20 kHz
                cells++
                if (aec.noiseGainAt(k) > limit) open++
            }
        }
        val share = open.toDouble() / cells
        println("[ns] steady noise: ${"%.3f".format(share * 100)}% of bin-blocks are more than 6 dB above the floor ($open of $cells)")
        assertTrue(share < 0.01, "under 1% of bin-blocks open in steady noise: ${share * 100}%")
    }

    /**
     * A held sound is the hard case for anything that learns "steady means noise".
     * A one-second vowel in noise must still be there at its end.
     */
    @Test fun aVowelHeldForASecondIsStillThere() {
        val size = 8 * rate
        val noise = white(size, -50.0, 41)
        val vowel = DoubleArray(size)
        val a = rms(-20.0)
        for (i in 4 * rate until 5 * rate) {
            val t = i.toDouble() / rate
            // 140 Hz and its harmonics, falling 6 dB each: a steady voiced sound.
            var v = 0.0
            for (h in 1..12) v += sin(2 * PI * 140 * h * t) / h
            vowel[i] = v * a * 0.7
        }
        val mic = DoubleArray(size) { vowel[it] + noise[it] }
        val out = run(mic, suppress = true)
        fun kept(from: Double, to: Double): Double {
            var dot = 0.0; var vv = 0.0
            for (i in (from * rate).toInt() until (to * rate).toInt()) { dot += out[i + lag] * vowel[i]; vv += vowel[i] * vowel[i] }
            return dot / vv
        }
        val start = kept(4.05, 4.25)
        val end = kept(4.75, 4.95)
        println("[ns] a vowel held one second: amplitude kept ${"%.3f".format(start)} at its start, ${"%.3f".format(end)} in its last 200 ms")
        assertTrue(start >= 0.9, "the vowel starts whole: $start")
        assertTrue(end >= 0.9, "and is still whole a second in: $end")
    }

    @Test fun theCostOfABlockIsSmall() {
        val noise = white(20 * rate, -45.0, 51)
        fun time(suppress: Boolean): Double {
            val aec = EchoCanceller(250, 100, 50, suppress)
            val frames = (0 until noise.size / frame).map { f -> ShortArray(frame) { noise[f * frame + it].roundToShort() } }
            // The far end too, so the adaptive filter is doing its whole work.
            for (f in frames.take(200)) { aec.farEnd(f); aec.capture(f) } // warm the JIT
            val t0 = System.nanoTime()
            for (f in frames.drop(200)) { aec.farEnd(f); aec.capture(f) }
            return (System.nanoTime() - t0) / 1e6 / ((frames.size - 200) * 2)
        }
        val off = minOf(time(false), time(false))
        val on = minOf(time(true), time(true))
        // The suppressor's own part, alone: one call per block on a spectrum.
        val ns = NoiseSuppressor()
        val rnd = Random(5)
        val spectra = Array(64) { DoubleArray(2 * AEC_BLOCK) { rnd.nextDouble(1.0, 1e6) } }
        repeat(20_000) { ns.gains(spectra[it % 64]) }
        val t0 = System.nanoTime()
        repeat(50_000) { ns.gains(spectra[it % 64]) }
        val alone = (System.nanoTime() - t0) / 1e3 / 50_000
        println(
            "[ns] cost per 10 ms block: whole microphone path ${"%.3f".format(on)} ms with the suppressor, ${"%.3f".format(off)} ms without; " +
                "the suppressor's own pass ${"%.1f".format(alone)} microseconds",
        )
        assertTrue(on < 2.0, "the whole path costs under 2 ms a 10 ms block: $on ms")
        assertTrue(alone < 200.0, "and the suppressor's own pass under 0.2 ms: $alone microseconds")
    }

    @Test fun theReportSaysTheFloorAndWhatWasTakenOff() {
        val lines = mutableListOf<String>()
        val aec = EchoCanceller().also { it.report = { l -> lines += l } }
        run(white(21 * rate, -50.0, 61), suppress = true, aec = aec)
        val noiseLines = lines.filter { it.startsWith("[noise] ") }
        println("[ns] report: $lines")
        assertEquals(2, noiseLines.size, "one [noise] line per ten seconds: $lines")
        val m = Regex("""^\[noise] floor=(-?[\d.]+)dBFS reduction=(-?[\d.]+)dB$""").find(noiseLines[1])
        assertTrue(m != null, "the line is numbers only: ${noiseLines[1]}")
        val floor = m.groupValues[1].toDouble()
        val reduction = m.groupValues[2].toDouble()
        assertTrue(abs(floor - -50.0) <= 1.5, "the floor reads the noise's level, -50 dBFS, within 1.5 dB: $floor")
        assertTrue(reduction in 12.0..15.5, "and the reduction what was taken off: $reduction")
        // The echo line's figure is the echo stages' alone: with nothing played they took nothing.
        val echo = Regex("""reduction=(-?[\d.]+)dB""").find(lines.last { it.startsWith("[echo] ") })!!.groupValues[1].toDouble()
        assertTrue(abs(echo) < 0.5, "the [echo] line does not count the noise gain: $echo dB in ${lines.last { it.startsWith("[echo] ") }}")
    }
}
