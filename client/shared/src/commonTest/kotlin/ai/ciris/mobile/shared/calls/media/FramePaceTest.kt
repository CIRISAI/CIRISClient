package ai.ciris.mobile.shared.calls.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** Test mode's sound comes at the pace it is played at, on a clock whose waits all end late, as a phone's do. */
@OptIn(ExperimentalCoroutinesApi::class)
class FramePaceTest {
    private fun TestScope.late() = FramePace(testScheduler.timeSource) { delay(it + 3.milliseconds) }

    private fun TestScope.sources(scope: CoroutineScope): Map<String, AudioSource> = mapOf(
        "the tone" to ToneSource(scope, 440.0, 8_000) { late() },
        "a supplied recording" to FileAudioSource(scope, PcmClip.open(ByteArrayMediaBytes(ByteArray(960 * 2 * 3))), { late() }) { throw it },
    )

    @Test
    fun aThousandFramesTakeTwentySecondsAndDontDrift() = runTest {
        for ((name, source) in sources(backgroundScope)) {
            val began = currentTime
            val at = mutableListOf<Long>()
            source.start { at += currentTime - began }
            testScheduler.runCurrent()
            advanceTimeBy(20_100)
            source.stop()
            assertTrue(at.size >= 1001, "$name: ${at.size} frames in 20.1 s")
            // The thousandth has been played when the next one is there.
            assertTrue(at[1000] in 20_000L..20_003L, "$name: a thousand frames took ${at[1000]} ms")
            at.take(1001).forEachIndexed { i, t -> assertTrue(t - i * 20L in 0L..3L, "$name: frame $i came at $t ms") }
        }
    }

    @Test
    fun heldUpForLongItSendsNoBurst() = runTest {
        for ((name, source) in sources(backgroundScope)) {
            val at = mutableListOf<Long>()
            var held = false
            val hold = FramePace(testScheduler.timeSource) { delay(if (at.size == 10 && !held) { held = true; 5_000.milliseconds } else it) }
            val s = if (source is ToneSource) ToneSource(backgroundScope, 440.0, 8_000) { hold }
            else FileAudioSource(backgroundScope, PcmClip.open(ByteArrayMediaBytes(ByteArray(960 * 2 * 3))), { hold }) { throw it }
            s.start { at += currentTime }
            advanceTimeBy(6_000)
            s.stop()
            assertTrue(held && at.size > 20, "$name: ${at.size}")
            val after = at.drop(11)
            assertTrue(after.zipWithNext().all { (a, b) -> b - a == 20L }, "$name after the hold: ${after.take(20)}")
        }
    }

    @Test
    fun startedAgainItBeginsAtOnce() = runTest {
        val at = mutableListOf<Long>()
        val tone = ToneSource(backgroundScope, 440.0, 8_000) { late() }
        tone.start { at += currentTime }
        advanceTimeBy(100)
        tone.stop()
        advanceTimeBy(10_000)
        val again = currentTime
        at.clear()
        tone.start { at += currentTime }
        advanceTimeBy(30)
        assertEquals(again, at.first())
        assertEquals(2, at.size)
    }
}
