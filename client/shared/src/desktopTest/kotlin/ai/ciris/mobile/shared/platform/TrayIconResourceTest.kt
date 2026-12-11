package ai.ciris.mobile.shared.platform

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CIRISClient#364: the tray icon named a resource no jar carried (`/ciris_icon.png`), AWT fetched a null
 * URL, and on macOS the app froze on "Agent Runtime Ready". The name the notifier asks for must be a
 * PNG the desktop jar really ships.
 */
class TrayIconResourceTest {
    private fun desktopResources(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val r = File(dir, "desktopApp/src/main/resources")
            if (r.isDirectory) return r
            dir = dir.parentFile
        }
        error("desktopApp/src/main/resources not found above ${File("").absolutePath}")
    }

    @Test
    fun theTrayIconIsAPngTheDesktopJarShips() {
        val f = File(desktopResources(), ScheduledTaskNotifications.TRAY_ICON.removePrefix("/"))
        assertTrue(f.isFile, "the notifier asks for ${ScheduledTaskNotifications.TRAY_ICON}, which desktopApp does not ship")
        assertNotNull(ImageIO.read(f), "${f.name} does not decode as an image")
    }

    /**
     * The other half of #364: the tray is built on the AWT event thread, never on the thread that
     * asked for a notification (on macOS that was the startup path, and AppKit work there froze the
     * app before READY). Nothing is built until the event thread runs what it was handed.
     */
    @Test
    fun theTrayIsBuiltOnlyInWhatTheEventThreadIsHanded() {
        val caller = Thread.currentThread()
        val posted = mutableListOf<Runnable>()
        var builtOn: Thread? = null
        val handed = ScheduledTaskNotifications.installTray(
            supported = { true },
            onEventThread = { posted += it },
            add = { builtOn = Thread.currentThread() },
        )
        assertTrue(handed)
        assertEquals(1, posted.size)
        assertNull(builtOn, "the tray was built on the caller's thread")
        val eventThread = Thread { posted.single().run() }.also { it.start(); it.join() }
        assertEquals(eventThread, builtOn)
        assertTrue(builtOn !== caller)
    }

    @Test
    fun aTrayThatCannotBeBuiltNeverReachesTheCaller() {
        val posted = mutableListOf<Runnable>()
        ScheduledTaskNotifications.installTray({ true }, { posted += it }, { throw IllegalStateException("AppKit") })
        posted.single().run()
        assertFalse(ScheduledTaskNotifications.installTray({ throw UnsupportedOperationException() }, { posted += it }, {}))
        assertFalse(ScheduledTaskNotifications.installTray({ false }, { error("not asked") }, { error("not built") }))
        assertEquals(1, posted.size)
    }
}
