package ai.ciris.mobile.shared.platform

import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File
import java.io.FilenameFilter

/**
 * The operating system's own file dialog, for every desktop pick.
 *
 * The pickers used Swing's `JFileChooser`, which draws its own window: no
 * sidebar of the person's places, no recent folders, no search, and a list
 * whose order cannot be changed by anything a person would think to press
 * (reported from a Linux and Windows test call on app 0.6.14). `java.awt.FileDialog`
 * asks the system instead, and needs no library:
 *
 *  - macOS: the system's open panel (`NSOpenPanel`).
 *  - Windows: the system's common Open dialog.
 *  - Linux: the GTK file chooser, when GTK 2.4+ or 3 can be loaded, which is
 *    every ordinary desktop install; it is GTK's dialog on KDE too, not KDE's.
 *    With no GTK at all the JDK draws its own plain X11 dialog instead.
 *
 * WHAT THE JDK DOES NOT GIVE, and so what this does not do:
 *
 *  - A FOLDER dialog exists on macOS only (`apple.awt.fileDialogForDirectories`).
 *    On Windows and Linux `FileDialog` cannot choose a folder, so the folder
 *    picker keeps Swing's chooser there ([folderDialogIsSystem]).
 *  - A type filter is asked for differently per system. macOS and GTK take a
 *    [FilenameFilter]. Windows ignores one (the JDK's own documentation), and
 *    takes a pattern in the name field instead, `*.png;*.jpg`, which a person
 *    can type over. No picker's filter was ever the gate: the chat checks the
 *    type again when the file arrives (`AttachmentTypes.isChatAttachable`), and
 *    Swing's chooser took a typed name too.
 *  - The title is the system's to draw, and macOS may draw none: AppKit has
 *    shown no title on an open panel since 10.11.
 *
 * EVERY CALL IS ON THE EVENT DISPATCH THREAD, and the callers put it there:
 * the dialog is modal, and a pick that throws is a cancelled pick, never a
 * crash (see the callers; a chooser off that thread once took a node down
 * mid-ceremony).
 */
internal object SystemFileDialog {
    enum class Os { MAC, WINDOWS, OTHER }

    /** `mac` is asked first: "Darwin" has "win" in it. */
    fun os(name: String? = System.getProperty("os.name")): Os {
        val n = name.orEmpty().lowercase()
        return when {
            "mac" in n || "darwin" in n -> Os.MAC
            "win" in n -> Os.WINDOWS
            else -> Os.OTHER
        }
    }

    /** Whether [fileName] ends in one of [extensions], whatever its case. A name with no extension matches none. */
    fun nameMatches(fileName: String, extensions: List<String>): Boolean {
        val ext = fileName.substringAfterLast('.', "")
        return ext.isNotEmpty() && extensions.any { it.equals(ext, ignoreCase = true) }
    }

    /** The pattern Windows is given in the name field for [extensions], or null when there is nothing to filter by. */
    fun windowsPattern(extensions: List<String>): String? =
        extensions.takeIf { it.isNotEmpty() }?.joinToString(";") { "*.$it" }

    /** Whether this system's folder dialog can be asked for through the JDK. macOS only. */
    fun folderDialogIsSystem(os: Os = os()): Boolean = os == Os.MAC

    /** Whether a file named [fileName] is one the caller asked for. */
    fun accepts(fileName: String, extensions: List<String>, acceptAll: Boolean): Boolean =
        acceptAll || extensions.isEmpty() || nameMatches(fileName, extensions)

    /**
     * The first answer of [ask] that is a file the caller asked for, or null when
     * the person cancelled. No system dialog can be trusted to hold the filter: on
     * Windows the pattern only fills the name field and the dialog's own filter
     * stays "All Files", and everywhere a name can be typed past the filter. So a
     * file of another type is not handed back; the dialog is shown again, at most
     * [MAX_ASKS] times, and then the pick counts as cancelled.
     */
    fun firstAccepted(extensions: List<String>, acceptAll: Boolean, ask: () -> File?): File? {
        repeat(MAX_ASKS) {
            val chosen = ask() ?: return null
            if (accepts(chosen.name, extensions, acceptAll)) return chosen
        }
        return null
    }

    const val MAX_ASKS = 3

    /**
     * Ask for one file. [extensions] narrows what is offered unless [acceptAll], and a
     * file of another type is never returned ([firstAccepted]). Null when the person cancelled.
     */
    fun chooseFile(title: String, extensions: List<String>, acceptAll: Boolean, os: Os = os()): File? =
        firstAccepted(extensions, acceptAll) { showOnce(title, extensions, acceptAll, os, several = false).firstOrNull() }

    /** Ask for files of these kinds, several at once. One of another kind, which a typed name can bring, is left out. */
    fun chooseFiles(title: String, extensions: List<String>, os: Os = os()): List<File> =
        showOnce(title, extensions, acceptAll = false, os, several = true).filter { nameMatches(it.name, extensions) }

    private fun showOnce(title: String, extensions: List<String>, acceptAll: Boolean, os: Os, several: Boolean): List<File> {
        val dialog = FileDialog(owner(), title, FileDialog.LOAD)
        try {
            dialog.isMultipleMode = several
            if (!acceptAll && extensions.isNotEmpty()) {
                if (os == Os.WINDOWS) {
                    dialog.file = windowsPattern(extensions)
                } else {
                    dialog.filenameFilter = FilenameFilter { _, name -> nameMatches(name, extensions) }
                }
            }
            dialog.isVisible = true // modal: returns when the person has answered
            return dialog.files.toList()
        } finally {
            dialog.dispose()
        }
    }

    /**
     * Ask for one folder with macOS's own panel, opened at [start]. Null when the
     * person cancelled. Only where [folderDialogIsSystem].
     *
     * The JDK reads `apple.awt.fileDialogForDirectories` as the panel opens, and
     * it is one switch for the whole process, so it is set for this dialog and
     * put back as it was when the dialog has closed.
     */
    fun chooseFolder(title: String, start: File?): String? {
        val before = System.getProperty(MAC_FOLDERS)
        System.setProperty(MAC_FOLDERS, "true")
        val dialog = FileDialog(owner(), title, FileDialog.LOAD)
        try {
            dialog.isMultipleMode = false
            start?.let { dialog.directory = it.absolutePath }
            dialog.isVisible = true
            return dialog.files.firstOrNull()?.absolutePath
        } finally {
            dialog.dispose()
            if (before == null) System.clearProperty(MAC_FOLDERS) else System.setProperty(MAC_FOLDERS, before)
        }
    }

    private const val MAC_FOLDERS = "apple.awt.fileDialogForDirectories"

    /** The app's window, so the dialog opens over it and not behind it. None is allowed. */
    private fun owner(): Frame? =
        (KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Frame)
            ?: Frame.getFrames().firstOrNull { it.isShowing }
}
