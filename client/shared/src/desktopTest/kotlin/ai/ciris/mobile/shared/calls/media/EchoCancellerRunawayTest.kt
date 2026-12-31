package ai.ciris.mobile.shared.calls.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * CIRISClient#766: the canceller must never put out more than the microphone gave.
 *
 * A headset (the microphone hears nothing of the speaker), steady sound played, and a
 * few speaker frames that never arrive, so that from then on the speaker has written
 * 20 to 100 ms less than the microphone has read. Nothing is random in the timing.
 * In v0.8.2 the output goes to full scale for about half a second, four to six
 * seconds after the frames went missing.
 */
class EchoCancellerRunawayTest {
    private val frame = CallAudioFormat.FRAME_SAMPLES

    private fun gaussian(rnd: Random) = sqrt(-2 * ln(1 - rnd.nextDouble())) * cos(2 * PI * rnd.nextDouble())

    /** The loudest sample the microphone gave and the loudest the canceller put out, in twelve seconds. */
    private fun loudest(missingFrames: Int): Pair<Int, Int> {
        val rnd = Random(1)
        // 50 ms assumed until a delay is measured, where the app assumes 100: the reference is then
        // read right up to what the speaker has written, as it is in the app once it has measured a
        // delay of 50 ms or less. Everything else is the canceller the app builds.
        val canceller = EchoCanceller(tailMs = 250, defaultDelayMs = 50)
        canceller.report = {}
        var given = 0
        var put = 0
        for (tick in 0 until 12 * 50) {
            // From 2.0 s on, [missingFrames] frames never reach the speaker.
            if (tick < 100 || tick >= 100 + missingFrames) {
                canceller.farEnd(ShortArray(frame) { (gaussian(rnd) * 3000).toInt().coerceIn(-32768, 32767).toShort() }) // about -21 dBFS
            }
            val mic = ShortArray(frame) { (gaussian(rnd) * 30).toInt().toShort() } // about -61 dBFS, and nothing of the speaker in it
            val out = canceller.capture(mic)
            for (s in mic) if (abs(s.toInt()) > given) given = abs(s.toInt())
            for (s in out) if (abs(s.toInt()) > put) put = abs(s.toInt())
        }
        return given to put
    }

    @Test fun speakerFramesThatNeverComeDoNotMakeItScreech() {
        val louder = (0..6).mapNotNull { missing ->
            val (given, put) = loudest(missing)
            if (put <= 2 * given) null else "$missing frames missing: the microphone gave at most $given, the canceller put out $put"
        }
        assertTrue(louder.isEmpty(), louder.joinToString("; "))
    }

    /** The filter alone: silence was read where sound is by now, and the move reads it again. */
    @Test fun aMoveThatFindsSoundWhereSilenceWasReadDoesNotRunAway() {
        val n = AEC_BLOCK
        val rnd = Random(2)
        val mdf = Mdf()
        val e = DoubleArray(n)
        val y = DoubleArray(n)
        fun sound(level: Double) = DoubleArray(n) { gaussian(rnd) * level }
        repeat(300) { mdf.process(sound(30.0), sound(3000.0), e, y) }
        repeat(500) { mdf.process(sound(30.0), DoubleArray(n), e, y) }
        mdf.shift(-2) { sound(3000.0) }
        var most = 0.0
        repeat(100) {
            mdf.process(sound(30.0), sound(3000.0), e, y)
            most = maxOf(most, e.maxOf { abs(it) })
        }
        assertTrue(most < 1000, "the microphone was at about 100, the filter put out $most")
    }

    /** Whatever makes it run away: the first such block already goes out as the microphone gave it, and the log has the reason. */
    @Test fun aFilterThatRunsAwayStartsOverAtOnceAndSaysWhy() {
        val n = AEC_BLOCK
        val rnd = Random(3)
        val mdf = Mdf()
        val e = DoubleArray(n)
        val y = DoubleArray(n)
        repeat(20_000) {
            val far = DoubleArray(n) { gaussian(rnd) * 200 }
            mdf.process(DoubleArray(n) { far[it] * 20 }, far, e, y) // learns, slowly, an echo twenty times as loud as what is played
        }
        mdf.takeRestart()
        val mic = DoubleArray(n) { gaussian(rnd) * 30 }
        mdf.process(mic, DoubleArray(n) { gaussian(rnd) * 3000 }, e, y)
        assertTrue(e.contentEquals(mic), "the first block that runs away is the microphone's own sound")
        assertTrue(mdf.takeRestart() != null, "and why it started over is kept for the log")
        assertTrue(mdf.takeRestart() == null, "once")
    }

    /** The net behind the filter: garbage from it is never sent louder than the microphone. */
    @Test fun whatLeavesTheSuppressorIsNeverLouderThanTheMicrophone() {
        val n = AEC_BLOCK
        val rnd = Random(4)
        val res = ResidualEchoSuppressor(n, null)
        val out = DoubleArray(n)
        var given = 0.0
        var put = 0.0
        repeat(200) {
            val mic = DoubleArray(n) { gaussian(rnd) * 30 }
            val garbage = DoubleArray(n) { gaussian(rnd) * 3_000_000 }
            res.process(garbage, garbage, mic, 1.0, out)
            for (v in mic) given += v * v
            for (v in out) put += v * v
        }
        assertTrue(put <= given * 1.01, "the microphone gave $given, $put went out")
    }

    /** A restart is a count in the ten-second line, never a line of its own: a headset call has several a minute. */
    @Test fun restartsAreCountedInTheReport() {
        val rnd = Random(5)
        val lines = mutableListOf<String>()
        val canceller = EchoCanceller().also { it.report = { l -> lines += l } }
        // Two sounds that have nothing to do with each other: the search finds delays that are not there.
        for (tick in 0 until 60 * 50) {
            canceller.farEnd(ShortArray(frame) { (gaussian(rnd) * 3000).toInt().toShort() })
            canceller.capture(ShortArray(frame) { (gaussian(rnd) * 1000).toInt().toShort() })
        }
        assertTrue(lines.all { it.startsWith("[echo] ") || it.startsWith("[noise] ") }, lines.joinToString("\n"))
        assertTrue(lines.count { it.startsWith("[echo] ") } == 6, "one line in ten seconds")
        assertTrue(lines.any { Regex("""restarts: .* \d+x""").containsMatchIn(it) }, lines.joinToString("\n"))
    }
}
