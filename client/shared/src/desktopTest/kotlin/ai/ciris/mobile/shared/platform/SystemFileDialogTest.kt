package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the system's file dialog is asked, per operating system. The dialog itself needs a display, so these are the
 * decisions around it; [DesktopPickersUseTheSystemDialogTest] holds that the pickers go through it at all.
 */
class SystemFileDialogTest {
    @Test fun theOperatingSystemIsReadFromItsName() {
        assertEquals(SystemFileDialog.Os.MAC, SystemFileDialog.os("Mac OS X"))
        assertEquals(SystemFileDialog.Os.MAC, SystemFileDialog.os("Darwin"), "Darwin has 'win' in it and is not Windows")
        assertEquals(SystemFileDialog.Os.WINDOWS, SystemFileDialog.os("Windows 11"))
        assertEquals(SystemFileDialog.Os.WINDOWS, SystemFileDialog.os("Windows Server 2022"))
        assertEquals(SystemFileDialog.Os.OTHER, SystemFileDialog.os("Linux"))
        assertEquals(SystemFileDialog.Os.OTHER, SystemFileDialog.os("FreeBSD"))
        assertEquals(SystemFileDialog.Os.OTHER, SystemFileDialog.os(null))
    }

    /** macOS and GTK are given this as the filter: the chat's own types, by the name's ending. */
    @Test fun aNameMatchesByItsExtensionWhateverItsCase() {
        val chat = AttachmentTypes.extensionsFor(PickedFile.ALLOWED_MIME_TYPES)
        assertTrue(chat.isNotEmpty())
        assertTrue(SystemFileDialog.nameMatches("holiday.jpg", chat))
        assertTrue(SystemFileDialog.nameMatches("HOLIDAY.JPG", chat))
        assertTrue(SystemFileDialog.nameMatches("notes.final.pdf", chat))
        assertFalse(SystemFileDialog.nameMatches("photo.heic", chat), "HEIC is refused, so it is not offered")
        assertFalse(SystemFileDialog.nameMatches("jpg", chat), "a name with no extension matches none")
        assertFalse(SystemFileDialog.nameMatches("archive.", chat))
        assertFalse(SystemFileDialog.nameMatches("anything.png", emptyList()))
    }

    /** Windows ignores a filter object and takes a pattern in the name field. */
    @Test fun windowsIsGivenThePatternForTheSameExtensions() {
        assertEquals("*.json", SystemFileDialog.windowsPattern(AttachmentTypes.extensionsFor(listOf("application/json"))))
        assertEquals("*.jpg;*.jpeg;*.png", SystemFileDialog.windowsPattern(listOf("jpg", "jpeg", "png")))
        assertNull(SystemFileDialog.windowsPattern(emptyList()), "nothing to filter by is no pattern, not an empty one")
    }

    /** The JDK can ask for a folder dialog on macOS only; the folder picker keeps Swing's chooser elsewhere. */
    @Test fun onlyMacOsHasASystemFolderDialogToAskFor() {
        assertTrue(SystemFileDialog.folderDialogIsSystem(SystemFileDialog.Os.MAC))
        assertFalse(SystemFileDialog.folderDialogIsSystem(SystemFileDialog.Os.WINDOWS))
        assertFalse(SystemFileDialog.folderDialogIsSystem(SystemFileDialog.Os.OTHER))
    }

    /**
     * Windows shows "All Files" whatever pattern is in the name field, so the dialog
     * is not the filter: a file of another type is never handed back (PR #514 review).
     */
    @Test fun aFileOfAnotherTypeIsNeverHandedBack() {
        val json = listOf("json")
        val answers = ArrayDeque(listOf(java.io.File("notes.txt"), java.io.File("seed.JSON")))
        assertEquals("seed.JSON", SystemFileDialog.firstAccepted(json, acceptAll = false) { answers.removeFirst() }?.name)

        var asks = 0
        assertNull(SystemFileDialog.firstAccepted(json, acceptAll = false) { asks += 1; java.io.File("still.txt") })
        assertEquals(SystemFileDialog.MAX_ASKS, asks, "it stops asking and counts as cancelled")

        assertNull(SystemFileDialog.firstAccepted(json, acceptAll = false) { null }, "a cancel is a cancel")
        assertEquals("any.bin", SystemFileDialog.firstAccepted(json, acceptAll = true) { java.io.File("any.bin") }?.name)
        assertEquals("any.bin", SystemFileDialog.firstAccepted(emptyList(), acceptAll = false) { java.io.File("any.bin") }?.name)
    }
}
