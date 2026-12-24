package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.localization.LocalizationHelper

/**
 * Write a debug bundle somewhere the user can actually reach it, and return a
 * human-readable description of where it went (or null if it could not be
 * written).
 *
 * Deliberately "save", not "share". Two of the three call sites are screens the
 * user is stuck on — a login that cannot exchange a token, a startup that never
 * completes — and on those screens a share sheet can itself fail or be
 * unavailable. A file on disk with a path we can name is the thing a user can
 * still get to us over any channel.
 *
 * The returned string is shown verbatim, so it must be a path or a location a
 * person can act on, not a status word.
 */
expect fun saveDebugBundle(fileName: String, content: String): String?

/**
 * Put the bundle on the clipboard. Separate from [saveDebugBundle] because on a
 * phone that cannot write shared storage, copy-and-paste into a chat is the only
 * remaining route out.
 */
expect fun copyToClipboard(text: String): Boolean

/**
 * Save a copy of a file's bytes somewhere the person can open it with their
 * own apps, and return where, in words they can act on ("Downloads/report.pdf"),
 * or null if it could not be written.
 *
 * The same locations as [saveDebugBundle], for the same reason: a place the
 * person can find again. Used by Files for anything the app does not preview
 * itself. Nothing here overwrites: an existing name gets a numbered sibling.
 */
expect fun saveFileCopy(fileName: String, mediaType: String, bytes: ByteArray): String?

/**
 * Where a person finds a file this app wrote on an iPhone or iPad, in words: the system's own Files app lists this app's
 * folder under the device. [listed] is whether it does, which the app's Info.plist decides. Without it the file is inside
 * the app, sharing is the way out, and only the app is named. Never the path: it is a place nobody can open.
 */
internal fun placeOnIphone(listed: Boolean, device: String, app: String, fileName: String): String {
    if (!listed) return "$app › $fileName"
    return listOf(LocalizationHelper.getString("mobile.saved_in_files_app"), device, app, fileName).joinToString(" › ")
}

/**
 * Whether this app can hand a file to the system share sheet (CIRISClient#249,
 * #477). Android where the app declares the logs FileProvider (`<package>.logs`,
 * CIRISAgent 2.17.0's manifest), and iOS, where the shared library presents the
 * sheet itself. False on desktop and the web, which have no share sheet: there
 * Share is hidden, Download still works and desktop offers the folder
 * ([canRevealFiles]).
 */
expect fun canShareFiles(): Boolean

/** Offer [bytes] as [fileName] to the share sheet. False when this app cannot. */
expect fun shareFile(fileName: String, mediaType: String, bytes: ByteArray): Boolean

/** Whether the folder holding a saved file can be opened for the person: desktop with a file manager. */
expect fun canRevealFiles(): Boolean

/** Open the folder holding the file at [path] (what [saveFileCopy] returned). False when it could not. */
expect fun revealFile(path: String): Boolean

/** One text entry of a zip (the log download's MANIFEST.txt), or null: absent, not a zip, or no unzip here. */
expect fun zipTextEntry(zip: ByteArray, name: String): String?
