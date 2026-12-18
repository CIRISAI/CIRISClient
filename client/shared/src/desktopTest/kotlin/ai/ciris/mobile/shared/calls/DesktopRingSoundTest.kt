package ai.ciris.mobile.shared.calls

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop's ring thread against a recorder in place of the output line: it writes
 * the pattern from its start, stops within a chunk of being told to, closes its line,
 * and a machine with no output device rings silently instead of failing. No sound.
 */
class DesktopRingSoundTest {

    private class Recorder(private val wanted: Int) : PcmOut {
        val written = mutableListOf<ByteArray>()
        val enough = CountDownLatch(1)
        val closed = CountDownLatch(1)
        override fun write(bytes: ByteArray) {
            synchronized(written) { written += bytes }
            if (written.size >= wanted) enough.countDown()
            Thread.sleep(2) // a real line blocks; an interrupt lands here
        }
        override fun close() = closed.countDown()
    }

    @Test fun itWritesThePatternFromItsStartAndStopsWhenTold() {
        val out = Recorder(wanted = 5)
        val opened = AtomicInteger()
        val ring = DesktopRingSound { opened.incrementAndGet(); out }
        ring.start()
        ring.start() // already ringing: one thread, one line
        assertTrue(out.enough.await(5, TimeUnit.SECONDS), "the ring wrote nothing")
        ring.stop()
        assertTrue(out.closed.await(5, TimeUnit.SECONDS), "the line was left open")
        assertEquals(1, opened.get())
        val first = synchronized(out.written) { out.written.take(2) }
        assertEquals(RingPattern.bytes(0, DesktopRingSound.CHUNK).toList(), first[0].toList())
        assertEquals(RingPattern.bytes(DesktopRingSound.CHUNK.toLong(), DesktopRingSound.CHUNK).toList(), first[1].toList())
        val after = synchronized(out.written) { out.written.size }
        Thread.sleep(100)
        assertEquals(after, synchronized(out.written) { out.written.size }, "it kept writing after stop")
    }

    @Test fun ringingAgainOpensANewLine() {
        val opened = AtomicInteger()
        val outs = mutableListOf<Recorder>()
        val ring = DesktopRingSound { opened.incrementAndGet(); Recorder(1).also { synchronized(outs) { outs += it } } }
        repeat(2) { i ->
            ring.start()
            val deadline = System.currentTimeMillis() + 5_000
            while (opened.get() <= i && System.currentTimeMillis() < deadline) Thread.sleep(5)
            val out = synchronized(outs) { outs[i] }
            assertTrue(out.enough.await(5, TimeUnit.SECONDS))
            ring.stop()
            assertTrue(out.closed.await(5, TimeUnit.SECONDS))
        }
        assertEquals(2, opened.get())
    }

    @Test fun aMachineWithNoOutputDeviceRingsSilently() {
        val asked = CountDownLatch(1)
        val ring = DesktopRingSound { asked.countDown(); null }
        ring.start()
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        ring.stop()
        val failing = DesktopRingSound { asked.countDown(); error("LineUnavailableException") }
        failing.start()
        failing.stop()
    }
}
