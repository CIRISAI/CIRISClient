package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CSD-134 "Ringing": the ring's sound and the system's notice, through the seams a test
 * replaces (CIRISClient#510). Nothing here makes a sound. The ring comes and goes through
 * a real [RingWatcher], so "stops on answer" is the watcher's answer and not a list
 * emptied by hand.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RingAlertsTest {

    private class Sound : RingSound {
        val calls = mutableListOf<String>()
        override fun start() { calls += "start" }
        override fun stop() { calls += "stop" }
    }

    private class Notices : RingNotifier {
        val calls = mutableListOf<String>()
        override fun show(room: String, title: String, text: String) { calls += "show $room: $title / $text" }
        override fun clear(room: String) { calls += "clear $room" }
    }

    private class Ring : RingTransport {
        var declined = mutableListOf<String>()
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
        override suspend fun ringingNow(): List<IncomingRing> = emptyList()
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer {
            declined += "$room ${reason.wire}"
            return DeclineAnswer.Declined(callerTold = true)
        }
    }

    private fun ring(room: String, call: String = "c-$room") = IncomingRing(room, call, "n-$room", "p-$room", false, null)

    /** The banner's wiring without the banner: what rings (not the room this device is in a call in) goes to the alerts. */
    private class Rig(scope: TestScope, front: Boolean = true) {
        val sound = Sound()
        val notices = Notices()
        var inFront = front
        var inCallRoom: String? = null
        val transport = Ring()
        val watcher = RingWatcher(transport, scope.backgroundScope)
        val alerts = RingAlerts(sound, notices) { inFront }

        init {
            watcher.ringing.onEach { refresh() }.launchIn(scope.backgroundScope)
        }

        fun refresh() = alerts.update(
            watcher.ringing.value.filter { it.room != inCallRoom }.map { RingNotice(it.room, "Ada is calling", "Open CIRIS to answer or decline.") },
            inCall = inCallRoom != null,
        )
    }

    @Test fun aRingStartsTheSoundOnce() = runTest {
        val r = Rig(this)
        runCurrent()
        assertEquals(emptyList(), r.sound.calls)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        assertEquals(listOf("start"), r.sound.calls)
        assertTrue(r.alerts.sounding.value)
        // The same ring said again, and a second room ringing, do not start it twice.
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.apply(RingEvent.Ringing(ring("b"))); runCurrent()
        assertEquals(listOf("start"), r.sound.calls)
    }

    @Test fun answeringStopsIt() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.answered("a"); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
        assertFalse(r.alerts.sounding.value)
    }

    @Test fun decliningStopsItAndTellsTheCaller() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.decline("a", DeclineReason.DECLINED); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
        assertEquals(listOf("a declined"), r.transport.declined)
    }

    @Test fun theRingTimingOutStopsIt() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.apply(RingEvent.Ended("a", "c-a", RingEndReason.TIMEOUT)); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
    }

    @Test fun theCallerGivingUpStopsIt() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.apply(RingEvent.Ended("a", "c-a", RingEndReason.CANCELLED)); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
    }

    @Test fun answeringOnAnotherDeviceStopsItHere() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.apply(RingEvent.Ended("a", "c-a", RingEndReason.ANSWERED_ELSEWHERE)); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
    }

    @Test fun theStreamSayingNothingRingsAnyMoreStopsIt() = runTest {
        // The stream reopened and its first frame lists no ring: the one held is over.
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.apply(RingEvent.Now(emptyList())); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
    }

    @Test fun twoRingsSoundUntilTheLastOneEnds() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.watcher.apply(RingEvent.Ringing(ring("b"))); runCurrent()
        r.watcher.apply(RingEvent.Ended("a", "c-a", RingEndReason.CANCELLED)); runCurrent()
        assertEquals(listOf("start"), r.sound.calls)
        r.watcher.decline("b", DeclineReason.DECLINED); runCurrent()
        assertEquals(listOf("start", "stop"), r.sound.calls)
    }

    @Test fun aRingWhileInACallShowsTheBannerAndMakesNoSound() = runTest {
        val r = Rig(this)
        r.inCallRoom = "other"
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        assertEquals(emptyList(), r.sound.calls)
        assertFalse(r.alerts.sounding.value)
        // The call here ends while it still rings: now it sounds.
        r.inCallRoom = null; r.refresh()
        assertEquals(listOf("start"), r.sound.calls)
    }

    @Test fun joiningACallWhileItRingsStopsTheSound() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.inCallRoom = "other"; r.refresh()
        assertEquals(listOf("start", "stop"), r.sound.calls)
    }

    @Test fun aCallTheRoomIsOnlyToldOfMakesNoSound() = runTest {
        // alert: notify. A notice is a line with Join, not a ring.
        val r = Rig(this)
        r.watcher.apply(RingEvent.Notice(ring("a"))); runCurrent()
        assertEquals(emptyList(), r.sound.calls)
        assertEquals(emptyList(), r.notices.calls)
    }

    @Test fun theSurfaceGoingAwayStopsTheSound() = runTest {
        val r = Rig(this)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.alerts.stop()
        assertEquals(listOf("start", "stop"), r.sound.calls)
        r.alerts.stop()
        assertEquals(listOf("start", "stop"), r.sound.calls, "stopping twice stops once")
    }

    @Test fun aRingWhileTheAppIsInFrontIsNotGivenToTheSystem() = runTest {
        val r = Rig(this, front = true)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        assertEquals(emptyList(), r.notices.calls)
        // Leaving the app while it rings does not send a late notice for a ring already seen.
        r.inFront = false; r.refresh()
        assertEquals(emptyList(), r.notices.calls)
    }

    @Test fun aRingWhileTheAppIsNotInFrontIsGivenToTheSystemOnceAndTakenBack() = runTest {
        val r = Rig(this, front = false)
        r.watcher.apply(RingEvent.Ringing(ring("a"))); runCurrent()
        r.refresh(); r.refresh()
        assertEquals(listOf("show a: Ada is calling / Open CIRIS to answer or decline."), r.notices.calls)
        assertEquals(listOf("start"), r.sound.calls, "the sound plays too: the app is running")
        r.watcher.apply(RingEvent.Ended("a", "c-a", RingEndReason.TIMEOUT)); runCurrent()
        assertEquals("clear a", r.notices.calls.last())
        assertEquals(2, r.notices.calls.size)
    }

    @Test fun aSoundThatCannotStartDoesNotBreakTheRing() = runTest {
        val broken = object : RingSound {
            override fun start() = error("no output device")
            override fun stop() = error("no output device")
        }
        val alerts = RingAlerts(broken)
        alerts.update(listOf(RingNotice("a", "t", "x")), inCall = false)
        alerts.update(emptyList(), inCall = false)
        assertFalse(alerts.sounding.value)
    }

    @Test fun theTestRunnersSoundIsSilentAndStillReported() {
        val alerts = RingAlerts(QuietRingSound)
        alerts.update(listOf(RingNotice("a", "t", "x")), inCall = false)
        assertTrue(alerts.sounding.value, "the banner's tag says `sound`; nothing is played")
    }

    @Test fun thePatternIsTwoSecondsOfToneAndFourOfQuiet() {
        val rate = RingPattern.SAMPLE_RATE
        val cycle = RingPattern.samples(0, rate * 6)
        assertTrue(cycle.slice(rate / 2 until rate).any { kotlin.math.abs(it.toInt()) > 2_000 }, "tone in the first two seconds")
        assertTrue(cycle.slice(rate * 2 until rate * 6).all { it.toInt() == 0 }, "quiet for the other four")
        assertTrue(cycle.all { kotlin.math.abs(it.toInt()) <= RingPattern.PEAK }, "never above its peak")
        assertEquals(0, cycle[0].toInt(), "it fades in, so it does not click")
        // It repeats, and a read may start anywhere.
        assertEquals(cycle.slice(100 until 200), RingPattern.samples(rate * 6L + 100, 100).toList())
        val b = RingPattern.bytes(4_800, 2)
        val s = RingPattern.samples(4_800, 2)
        assertEquals(s[0].toInt(), (b[0].toInt() and 0xFF) or (b[1].toInt() shl 8), "little-endian 16-bit")
    }
}
