package ai.ciris.mobile.shared.calls.media

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * After the app stood still for a moment, the echo is taken off again within seconds.
 *
 * Loudspeakers: the microphone hears the speaker, 60 ms later and a third as loud, and nobody talks at
 * this end. The sound goes through lines as the desktop has them: the app keeps the speaker's line
 * filled and reads the microphone's, and the hardware goes on playing and recording while the app stands
 * still for 250 ms. Afterwards the speaker has written 160 ms less than the microphone has read, the
 * canceller follows, and the filter is moved by 16 of its 25 partitions: what it had learned is gone.
 * A filter that goes on taking the small steps of one that has learned lets the echo pass for most of a
 * minute. Nothing is random in the timing.
 */
class EchoCancellerStallTest {
    private val frame = CallAudioFormat.FRAME_SAMPLES
    private val lineFrames = 6      // DesktopSpeakerSink.LINE_FRAMES
    private val lowWaterFrames = 2  // DesktopSpeakerSink.LOW_WATER_FRAMES
    private val maxQueued = 5       // DesktopSpeakerSink.MAX_QUEUED
    private val micFrames = 16      // DesktopMicrophoneSource: FRAME_BYTES * 16

    private fun gaussian(rnd: Random) = sqrt(-2 * ln(1 - rnd.nextDouble())) * cos(2 * PI * rnd.nextDouble())

    /**
     * How many dB the canceller takes off the echo, for each window of [windowSeconds], in a call of
     * [seconds] in which the app stands still for 250 ms at each of [stallsAtSeconds].
     */
    private fun takenOff(seconds: Int, stallsAtSeconds: List<Int>, windowSeconds: Int = 5): List<Double> {
        val rnd = Random(1)
        val canceller = EchoCanceller()
        canceller.report = {}
        val echoDelay = 60 * CallAudioFormat.SAMPLE_RATE / 1000
        val played = DoubleArray(echoDelay + frame)          // what the speaker played, the newest frame last
        val queue = ArrayDeque<ShortArray>()                  // what the call has ready for the speaker
        val late = ArrayList<ShortArray>()                    // what arrived while the app stood still
        val speakerLine = ArrayDeque<ShortArray>()            // written, not played yet
        val micLine = ArrayDeque<ShortArray>()                // recorded, not read yet
        val silence = ShortArray(frame)
        val taken = ArrayList<Double>()
        var given = 0.0
        var put = 0.0
        var read = 0
        var stalledFor = 0
        for (tick in 0 until seconds * 50) {
            if (stallsAtSeconds.any { it * 50 == tick }) stalledFor = 250 / 20
            val running = stalledFor == 0
            if (!running) stalledFor--

            // What the other end said in this tick reaches the app now, or when it runs again.
            // About -21 dBFS, steadily.
            val said = ShortArray(frame) { (gaussian(rnd) * 3000).toInt().coerceIn(-32768, 32767).toShort() }
            if (running) {
                for (f in late + listOf(said)) { queue.addLast(f); while (queue.size > maxQueued) queue.removeFirst() }
                late.clear()
            } else {
                late += said
            }

            // The app's speaker thread: a frame when there is one and room, silence when the line is nearly dry.
            if (running) {
                while (speakerLine.size < lineFrames) {
                    val next = queue.removeFirstOrNull()
                        ?: (if (speakerLine.size < lowWaterFrames) silence else null)
                        ?: break
                    speakerLine.addLast(next)
                    canceller.farEnd(next)
                }
            }

            // The hardware plays a frame (nothing when the line ran dry) and records one.
            val now = speakerLine.removeFirstOrNull()
            played.copyInto(played, 0, frame, played.size)
            for (i in 0 until frame) played[echoDelay + i] = now?.get(i)?.toDouble() ?: 0.0
            val mic = ShortArray(frame) {
                (played[it] * 0.3 + gaussian(rnd) * 0.6).toInt().coerceIn(-32768, 32767).toShort()
            }
            if (micLine.size < micFrames) micLine.addLast(mic)

            // The app's microphone thread reads everything that is there.
            if (running) {
                while (true) {
                    val heard = micLine.removeFirstOrNull() ?: break
                    val out = canceller.capture(heard)
                    for (s in heard) given += s.toDouble() * s
                    for (s in out) put += s.toDouble() * s
                    read++
                    if (read % (windowSeconds * 50) == 0) {
                        taken += 10 * log10((given + 1) / (put + 1))
                        given = 0.0
                        put = 0.0
                    }
                }
            }
        }
        return taken
    }

    /** One stall, 10 s into the call: ten seconds later the echo is gone again, as it was before. */
    @Test fun afterAStallTheEchoIsTakenOffAgainWithinTenSeconds() {
        val taken = takenOff(seconds = 25, stallsAtSeconds = listOf(10))
        val perWindow = "${taken.map { it.toInt() }} dB per 5 s"
        assertTrue(taken[1] > 30, "before the stall the echo must be gone, or this test shows nothing: $perWindow")
        assertTrue(taken[4] > 30, "10 s after the stall, more than 30 dB is taken off again; it was $perWindow")
    }

    /** And after every one of several: the second and third find a filter that has moved before. */
    @Test fun everyStallInARowIsRecoveredFrom() {
        val taken = takenOff(seconds = 55, stallsAtSeconds = listOf(10, 25, 40))
        val perWindow = "${taken.map { it.toInt() }} dB per 5 s"
        assertTrue(listOf(4, 7, 10).all { taken[it] > 30 }, "10 s after each stall, more than 30 dB is taken off again; it was $perWindow")
    }
}
