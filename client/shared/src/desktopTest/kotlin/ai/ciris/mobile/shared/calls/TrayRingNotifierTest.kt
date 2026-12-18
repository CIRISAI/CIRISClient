package ai.ciris.mobile.shared.calls

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * CSD-134, the system's notice of a ring on a desktop: it is given from a tray icon that is
 * there for that ring, and taking the ring's notice back removes the icon (PR #516 review:
 * a no-op left a notice saying someone is calling after the ring had ended). A recorder in
 * place of the tray; no tray is touched.
 */
class TrayRingNotifierTest {

    private class Tray(private val has: Boolean = true) : RingTray {
        val log = mutableListOf<String>()
        var next = 0
        override fun put(tooltip: String): RingTrayIcon? {
            if (!has) return null
            val id = ++next
            log += "put#$id $tooltip"
            return object : RingTrayIcon {
                override fun say(title: String, text: String) { log += "say#$id $title | $text" }
                override fun remove() { log += "remove#$id" }
            }
        }
    }

    /**
     * The app's standing tray as [ai.ciris.mobile.shared.platform.ScheduledTaskNotifications] keeps
     * it: set up the first time a notice is asked for, on an event thread that runs what it is
     * handed in order and only when [drain] is called. The icon is there once its setup has run.
     */
    private class StandingTray(private val supported: Boolean = true) {
        val posted = ArrayDeque<Runnable>()
        val said = mutableListOf<String>()
        var missing = 0
        private var setUp = false
        private var icon: ((String, String) -> Unit)? = null

        fun say(title: String, text: String) {
            val n = ai.ciris.mobile.shared.platform.ScheduledTaskNotifications
            if (!setUp) {
                setUp = true
                n.installTray({ supported }, { posted += it }, { icon = { t, m -> said += "$t | $m" } })
            }
            n.sayOnTray({ posted += it }, { icon }, title, text, { missing++ })
        }

        fun drain() { while (posted.isNotEmpty()) posted.removeFirst().run() }
    }

    private object NoSound : RingSound {
        override fun start() = Unit
        override fun stop() = Unit
    }

    @Test fun theFirstRingOfARunIsNoticedThoughTheStandingIconIsNotThereYet() {
        // PR #516 review: the icon was read before its setup had run, the notice went to the
        // console, and the room was marked as noticed, so nothing said it again.
        val tray = StandingTray()
        val alerts = RingAlerts(NoSound, MacStandingNotifier(tray::say), inFront = { false })
        val ring = RingNotice("room-1", "Ada is calling", "Open CIRIS to answer or decline.")
        alerts.update(listOf(ring), inCall = false)
        assertTrue(tray.said.isEmpty(), "nothing is said before the event thread has run the icon's setup")
        assertEquals(0, tray.missing, "and the notice is not given up while the icon is still to come")
        tray.drain()
        assertEquals(listOf("Ada is calling | Open CIRIS to answer or decline."), tray.said)
        assertEquals(0, tray.missing)
        // Once per ring: the same ring seen again says nothing more.
        alerts.update(listOf(ring), inCall = false)
        tray.drain()
        assertEquals(1, tray.said.size)
        // A later ring, with the icon long there, is said as soon as the event thread runs.
        alerts.update(listOf(ring, RingNotice("room-2", "Sam is calling", "t")), inCall = false)
        tray.drain()
        assertEquals(listOf("Ada is calling | Open CIRIS to answer or decline.", "Sam is calling | t"), tray.said)
    }

    @Test fun twoRingsBeforeTheIconIsThereAreBothNoticedInOrder() {
        val tray = StandingTray()
        val n = MacStandingNotifier(tray::say)
        n.show("room-1", "Ada is calling", "t")
        n.show("room-2", "Sam is calling", "t")
        tray.drain()
        assertEquals(listOf("Ada is calling | t", "Sam is calling | t"), tray.said)
    }

    @Test fun aDesktopWithNoStandingTrayGivesUpOnceAndDoesNotFail() {
        val tray = StandingTray(supported = false)
        MacStandingNotifier(tray::say).show("room-1", "Ada is calling", "t")
        tray.drain()
        assertTrue(tray.said.isEmpty())
        assertEquals(1, tray.missing)
        // A notice that throws, and an event thread that cannot be reached, stop at the notifier.
        val n = ai.ciris.mobile.shared.platform.ScheduledTaskNotifications
        var gaveUp = 0
        n.sayOnTray({ it.run() }, { { _, _ -> throw IllegalStateException("AppKit") } }, "a", "b", { gaveUp++ })
        n.sayOnTray({ throw IllegalStateException("headless") }, { null }, "a", "b", { gaveUp++ })
        n.sayOnTray({ it.run() }, { throw IllegalStateException("tray") }, "a", "b", { throw IllegalStateException("log") })
        assertEquals(2, gaveUp)
    }

    @Test fun aRingsNoticeIsGivenFromItsOwnIconAndGoesWithIt() {
        val tray = Tray()
        val n = TrayRingNotifier(tray)
        n.show("room-1", "Ada is calling", "Open CIRIS to answer or decline.")
        assertEquals(listOf("put#1 Ada is calling", "say#1 Ada is calling | Open CIRIS to answer or decline."), tray.log)
        n.clear("room-1")
        assertEquals("remove#1", tray.log.last(), "the ring ended: its icon, and the notice with it, is taken away")
        // Taken back once: a second end of the same ring removes nothing.
        n.clear("room-1")
        assertEquals(3, tray.log.size)
    }

    @Test fun oneNoticePerRingAndEachRingsOwnIsTheOneRemoved() {
        val tray = Tray()
        val n = TrayRingNotifier(tray)
        n.show("room-1", "Ada is calling", "t")
        n.show("room-1", "Ada is calling", "t")
        assertEquals(1, tray.next, "a ring that is shown again is not a second icon")
        n.show("room-2", "Sam is calling", "t")
        n.clear("room-1")
        assertEquals("remove#1", tray.log.last())
        assertTrue("remove#2" !in tray.log, "the other ring is still ringing")
        // The same room ringing again later is a new ring, with a new notice.
        n.show("room-1", "Ada is calling", "t")
        assertEquals(3, tray.next)
        n.clear("room-2"); n.clear("room-1")
        assertEquals(listOf("remove#1", "remove#2", "remove#3"), tray.log.filter { it.startsWith("remove") })
    }

    @Test fun aRingThatWasNeverShownTakesNothingBack() {
        val tray = Tray()
        TrayRingNotifier(tray).clear("room-9")
        assertTrue(tray.log.isEmpty())
    }

    @Test fun aDesktopWithNoTrayGivesNoNoticeAndDoesNotFail() {
        val tray = Tray(has = false)
        val n = TrayRingNotifier(tray)
        n.show("room-1", "Ada is calling", "t")
        n.clear("room-1")
        assertTrue(tray.log.isEmpty())
    }

    @Test fun aTrayThatThrowsCostsTheNoticeAndNothingElse() {
        val n = TrayRingNotifier { throw UnsupportedOperationException("no tray") }
        n.show("room-1", "Ada is calling", "t")
        n.clear("room-1")
    }

    @Test fun windowsAndLinuxTakeTheNoticeBackAndMacOsIsTheDeclaredLimit() {
        val tray = Tray()
        for (os in listOf("Windows 11", "Linux")) {
            val n = assertIs<TrayRingNotifier>(desktopRingNotifier(os, tray))
            n.show("r", "Ada is calling", "t"); n.clear("r")
        }
        assertEquals(2, tray.log.count { it.startsWith("remove") })
        // macOS posts from the app's standing icon and cannot withdraw (csd:code_gaps ring-notice-stays-macos):
        // it must not be handed the per-ring tray, whose removal would take nothing back there.
        val before = tray.log.size
        val mac = desktopRingNotifier("Mac OS X", tray)
        assertIs<MacStandingNotifier>(mac)
        mac.clear("r")
        assertEquals(before, tray.log.size)
    }
}
