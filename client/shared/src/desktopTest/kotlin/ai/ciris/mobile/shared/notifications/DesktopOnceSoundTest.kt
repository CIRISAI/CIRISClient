package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.calls.DesktopRingSound
import ai.ciris.mobile.shared.calls.PcmOut
import ai.ciris.mobile.shared.sounds.Sounds
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop's sound for a new message against a recorder in place of the output line: the whole sound once, quiet
 * behind it so that closing the line cuts none of it, and the line closed. No sound.
 */
class DesktopOnceSoundTest {
    private class Recorder(private val hold: CountDownLatch? = null) : PcmOut {
        val written = java.io.ByteArrayOutputStream()
        val closed = CountDownLatch(1)
        override fun write(bytes: ByteArray) { hold?.await(5, TimeUnit.SECONDS); synchronized(written) { written.write(bytes) } }
        override fun close() = closed.countDown()
    }

    @Test fun theWholeSoundIsWrittenOnceWithQuietBehindItAndTheLineIsClosed() {
        val out = Recorder()
        val sound = Sounds.message("chime")!!
        DesktopOnceSound { out }.play(sound)
        assertTrue(out.closed.await(5, TimeUnit.SECONDS), "the line was left open")
        val all = Sounds.SAMPLE_RATE * sound.lengthMs / 1000
        val got = out.written.toByteArray()
        assertEquals(sound.bytes(0, all).toList(), got.take(all * 2))
        val tail = got.drop(all * 2)
        assertEquals(DesktopRingSound.CHUNK * 2 * DesktopOnceSound.TAIL_CHUNKS, tail.size)
        assertTrue(tail.all { it == 0.toByte() }, "what follows the sound is quiet")
        assertTrue(got.take(all * 2).any { it != 0.toByte() }, "the sound itself is not")
    }

    @Test fun oneAskedForWhileOnePlaysIsNotPlayed() {
        val hold = CountDownLatch(1)
        var opened = 0
        val out = Recorder(hold)
        val player = DesktopOnceSound { opened++; out }
        player.play(Sounds.message("tick")!!)
        player.play(Sounds.message("chime")!!)
        hold.countDown()
        assertTrue(out.closed.await(5, TimeUnit.SECONDS))
        assertEquals(1, opened)
        val tick = Sounds.message("tick")!!
        assertEquals(Sounds.SAMPLE_RATE * tick.lengthMs / 1000 * 2 + DesktopRingSound.CHUNK * 2 * DesktopOnceSound.TAIL_CHUNKS, out.written.size())
    }

    @Test fun aMachineWithoutAnOutputMakesNoSoundAndTheNextOneIsStillPlayed() {
        var line: PcmOut? = null
        val player = DesktopOnceSound { line }
        player.play(Sounds.message("tick")!!)
        val out = Recorder()
        line = out
        // The one without a line lets go by itself; asked again until it has.
        var played = false
        for (i in 0 until 50) {
            player.play(Sounds.message("tick")!!)
            if (out.closed.await(100, TimeUnit.MILLISECONDS)) { played = true; break }
        }
        assertTrue(played, "after a sound that found no line, none was played any more")
    }
}
