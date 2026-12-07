package ai.ciris.mobile.shared.platform

import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertNotNull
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
}
