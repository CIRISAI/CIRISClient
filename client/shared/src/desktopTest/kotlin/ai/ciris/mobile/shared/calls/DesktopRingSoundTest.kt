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

    /**
     * A line as the JDK's is: its write waits, and an interrupt that lands in the wait is taken
     * and cleared there (`DirectAudioDevice.DirectDL.write`). The ring still has to stop.
     */
    private class SwallowingLine : PcmOut {
        val writes = AtomicInteger()
        val inWait = CountDownLatch(1)
        val closed = CountDownLatch(1)
        private val lock = Object()
        override fun write(bytes: ByteArray) {
            writes.incrementAndGet()
            inWait.countDown()
            try { synchronized(lock) { lock.wait(40) } } catch (_: InterruptedException) {}
        }
        override fun close() = closed.countDown()
    }

    @Test fun itStopsWhenTheLineTakesTheInterrupt() {
        val out = SwallowingLine()
        val ring = DesktopRingSound { out }
        ring.start()
        assertTrue(out.inWait.await(5, TimeUnit.SECONDS), "the ring wrote nothing")
        Thread.sleep(10) // the thread is in the line's wait, where the interrupt is lost
        ring.stop()
        assertTrue(out.closed.await(2, TimeUnit.SECONDS), "the ring went on sounding after it was told to stop")
        val after = out.writes.get()
        Thread.sleep(150)
        assertEquals(after, out.writes.get(), "it kept writing after stop")
    }

    @Test fun aRingStoppedAndStartedAtOnceLeavesOneRingSounding() {
        val outs = mutableListOf<SwallowingLine>()
        val ring = DesktopRingSound { SwallowingLine().also { synchronized(outs) { outs += it } } }
        ring.start()
        val deadline = System.currentTimeMillis() + 5_000
        while (synchronized(outs) { outs.isEmpty() } && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(outs[0].inWait.await(5, TimeUnit.SECONDS))
        ring.stop()
        ring.start() // the first thread may still be alive: the new ring is its own
        while (synchronized(outs) { outs.size < 2 } && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertTrue(outs[0].closed.await(2, TimeUnit.SECONDS), "the first ring was not ended")
        assertTrue(outs[1].inWait.await(5, TimeUnit.SECONDS), "the second ring did not sound")
        ring.stop()
        assertTrue(outs[1].closed.await(2, TimeUnit.SECONDS), "the second ring was not ended")
    }

    /**
     * The real output line, where this machine has one, writing silence: the ring's line is
     * closed within a second of stop. The recorder above honours an interrupt and the real
     * line does not, which is how a ring that never stopped passed every test here. A machine
     * with no output device (a build runner) has nothing to open and the test says so.
     */
    @Test fun theRealLineStopsWithinASecond() {
        val line = runCatching { DesktopRingSound.defaultLine() }.getOrNull()
        if (line == null) {
            println("DesktopRingSoundTest: no output line on this machine; the real-line stop was not run")
            return
        }
        val closed = CountDownLatch(1)
        val writes = AtomicInteger()
        val out = object : PcmOut {
            override fun write(bytes: ByteArray) { writes.incrementAndGet(); line.write(bytes) }
            override fun close() { line.close(); closed.countDown() }
        }
        val ring = DesktopRingSound(bytes = { _, count -> ByteArray(count * 2) }) { out }
        ring.start()
        Thread.sleep(1_000) // long enough for the line's buffer to fill, so the thread waits in write
        assertTrue(writes.get() > 0, "the ring wrote nothing to the real line")
        ring.stop()
        assertTrue(closed.await(1, TimeUnit.SECONDS), "the real line was still being written a second after stop")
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
