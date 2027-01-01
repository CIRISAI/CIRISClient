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
        /** Today's ring is "start", as before there was a choice; another says its name. */
        override fun start(sound: ai.ciris.mobile.shared.sounds.Sound) { calls += if (sound.name == ai.ciris.mobile.shared.sounds.Sounds.DEFAULT) "start" else "start ${sound.name}" }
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

    // ── What the device says a ring does here (CSD-155) ──

    private fun told(room: String, tell: Tell?) = RingNotice(room, "Ada is calling", "Open CIRIS to answer or decline.", tell)

    @Test fun aRingTheDeviceSaysNothingAboutRingsAsItAlwaysDid() {
        val sound = Sound(); val notices = Notices()
        RingAlerts(sound, notices) { false }.update(listOf(told("a", null)), inCall = false)
        assertEquals(listOf("start"), sound.calls)
        assertEquals(1, notices.calls.size)
    }

    @Test fun theSoundIsTheOneTheDeviceNames() {
        val sound = Sound()
        val alerts = RingAlerts(sound)
        alerts.update(listOf(told("a", Tell(show = true, sound = "bell", vibrate = true))), inCall = false)
        assertEquals(listOf("start bell"), sound.calls)
        // Another ring while it plays does not change the sound, and nothing starts twice.
        alerts.update(listOf(told("a", Tell(true, "bell")), told("b", Tell(true, "pulse"))), inCall = false)
        assertEquals(listOf("start bell"), sound.calls)
    }

    @Test fun aNameThisAppDoesNotKnowPlaysTheDefault() {
        val sound = Sound()
        RingAlerts(sound).update(listOf(told("a", Tell(true, "from-a-newer-app"))), inCall = false)
        assertEquals(listOf("start"), sound.calls)
    }

    @Test fun aSilentRingIsShownAndMakesNoSound() {
        val sound = Sound(); val notices = Notices()
        val alerts = RingAlerts(sound, notices) { false }
        alerts.update(listOf(told("a", Tell(show = true, sound = null))), inCall = false)
        assertEquals(emptyList(), sound.calls)
        assertFalse(alerts.sounding.value)
        assertEquals(1, notices.calls.size, "the system's notice is still given: ${notices.calls}")
    }

    @Test fun vibrationOnlyMakesNoSound() {
        val sound = Sound()
        RingAlerts(sound).update(listOf(told("a", Tell(show = true, sound = "none", vibrate = true))), inCall = false)
        assertEquals(emptyList(), sound.calls)
    }

    @Test fun aRingTheDeviceSaysIsNotShownMakesNoSoundAndNoNotice() {
        val sound = Sound(); val notices = Notices()
        RingAlerts(sound, notices) { false }.update(listOf(told("a", Tell(show = false, sound = "bell"))), inCall = false)
        assertEquals(emptyList(), sound.calls)
        assertEquals(emptyList(), notices.calls)
    }

    @Test fun aSilencedRingDoesNotSilenceTheOneBesideIt() {
        val sound = Sound()
        val alerts = RingAlerts(sound)
        alerts.update(listOf(told("quiet", Tell(true, null)), told("loud", Tell(true, "pulse"))), inCall = false)
        assertEquals(listOf("start pulse"), sound.calls)
        alerts.update(listOf(told("quiet", Tell(true, null))), inCall = false)
        assertEquals(listOf("start pulse", "stop"), sound.calls, "the one that sounded has ended")
    }

    @Test fun inACallTheDevicesSoundIsStillNotPlayed() {
        val sound = Sound()
        RingAlerts(sound).update(listOf(told("a", Tell(true, "bell", throughDnd = true))), inCall = true)
        assertEquals(emptyList(), sound.calls, "the app only ever takes away")
    }

    @Test fun whatTheDeviceSaysIsReadFromARingAndAnUnreadableOneIsAsNone() {
        fun ring(tell: String) = IncomingRing.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """{"room":"r","call_id":"c","by":{"member":"n","person":"p"},"video":false$tell}""") as kotlinx.serialization.json.JsonObject)
        assertEquals(Tell(true, "bell", vibrate = true, throughDnd = true), ring(""","tell":{"show":true,"sound":"bell","vibrate":true,"through_dnd":true}""")?.tell)
        assertEquals(Tell(true, null), ring(""","tell":{"show":true,"sound":null,"vibrate":false,"through_dnd":false}""")?.tell)
        assertEquals(Tell(false), ring(""","tell":{"show":false}""")?.tell)
        assertEquals(null, ring("")?.tell, "a device that sends none")
        assertEquals(null, ring(""","tell":{"sound":"bell"}""")?.tell, "no `show`: not one this app can read, so it does as before")
        assertEquals(null, ring(""","tell":"ring"""")?.tell)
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

    /** iOS plays the ring from this: a wrong length or rate in the head is a ring that is not heard, or at another pitch. */
    @Test fun theRingAsAFileInMemorySaysWhatItHolds() {
        val n = 960
        val w = RingPattern.wav(n)
        fun le(at: Int, size: Int) = (0 until size).fold(0) { v, i -> v or ((w[at + i].toInt() and 0xFF) shl (8 * i)) }
        fun s(at: Int) = w.decodeToString(at, at + 4)
        assertEquals(listOf("RIFF", "WAVE", "fmt ", "data"), listOf(s(0), s(8), s(12), s(36)))
        assertEquals(listOf(w.size - 8, 16, 1, 1, RingPattern.SAMPLE_RATE, RingPattern.SAMPLE_RATE * 2, 2, 16, n * 2), listOf(le(4, 4), le(16, 4), le(20, 2), le(22, 2), le(24, 4), le(28, 4), le(32, 2), le(34, 2), le(40, 4)))
        assertEquals(44 + n * 2, w.size)
        assertEquals(RingPattern.bytes(0, n).toList(), w.drop(44))
    }
}
