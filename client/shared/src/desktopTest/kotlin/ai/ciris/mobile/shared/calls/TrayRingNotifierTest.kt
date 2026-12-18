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
        assertTrue(mac !is TrayRingNotifier)
        mac.clear("r")
        assertEquals(before, tray.log.size)
    }
}
