package ai.ciris.mobile.shared.platform

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Which dialog the desktop pickers open, read from what was compiled. A dialog cannot be opened on a build machine
 * (no display), so this asks the class files: what each picker's code refers to is what it can open.
 *
 * The file pickers (the chat paperclip, Files' add, the seed and amendment imports) open the operating system's own
 * dialog, `java.awt.FileDialog`, and no longer Swing's `JFileChooser`. The folder picker opens it where the JDK has
 * one for folders (macOS) and keeps Swing's elsewhere, so it refers to both.
 */
class DesktopPickersUseTheSystemDialogTest {
    private val pkg = "ai/ciris/mobile/shared/platform"
    private val swingChooser = "javax/swing/JFileChooser"
    private val systemDialog = "java/awt/FileDialog"

    /** Every compiled class whose simple name starts with [prefix], as the text of its bytes. */
    private fun classes(prefix: String): Map<String, String> {
        val anchor = Class.forName("ai.ciris.mobile.shared.platform.FilePicker_desktopKt")
        val root = File(anchor.protectionDomain.codeSource.location.toURI())
        assertTrue(root.isDirectory, "the desktop classes are a directory when tests run: $root")
        return File(root, pkg).listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".class") }
            .orEmpty().associate { it.name to it.readBytes().toString(Charsets.ISO_8859_1) }
    }

    @Test fun theFilePickersDoNotOpenSwingsChooser() {
        val picker = classes("FilePicker_desktopKt")
        assertTrue(picker.isNotEmpty(), "found no compiled file picker to read")
        val swing = picker.filterValues { swingChooser in it }.keys
        assertTrue(swing.isEmpty(), "the file picker still refers to JFileChooser in $swing")
    }

    @Test fun theSystemDialogIsWhatTheyOpen() {
        val picker = classes("FilePicker_desktopKt")
        val helper = classes("SystemFileDialog")
        assertTrue(helper.values.any { systemDialog in it }, "nothing in ${helper.keys} refers to java.awt.FileDialog")
        assertTrue(picker.values.any { "$pkg/SystemFileDialog" in it }, "the file picker does not go through SystemFileDialog")
        assertFalse(helper.values.any { swingChooser in it }, "the system dialog's own code must not fall back to Swing")
    }

    @Test fun theFolderPickerGoesThroughTheSystemDialogToo() {
        val folder = classes("DirectoryPicker_desktopKt")
        assertTrue(folder.isNotEmpty(), "found no compiled folder picker to read")
        assertTrue(folder.values.any { "$pkg/SystemFileDialog" in it }, "the folder picker does not go through SystemFileDialog")
    }
}
