package ai.ciris.mobile.shared.platform

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.UIKit.popoverPresentationController
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.create
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.writeToFile
import platform.UIKit.UIPasteboard

/**
 * iOS: Documents, so the file is visible in Files.app when sharing is enabled.
 *
 * THE OPT-IN IS NOT DECORATION — without it this file does not compile, and it
 * did not: `:shared:compileKotlinIosArm64` failed on it, which is why the
 * 0.5.191 publish produced an Android .aar and NO iOS XCFramework. The
 * `writeToFile(..., error)` overload takes a `CPointer<ObjCObjectVar<NSError?>>`
 * for its last argument, and passing even a `null` for one is foreign-API use.
 * Every other file in iosMain that touches cinterop already carries this; this
 * one arrived from the vendor without it and nothing on Linux or Android could
 * see that, because only a macOS runner compiles this target.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun saveDebugBundle(fileName: String, content: String): String? = runCatching {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    val dir = dirs.firstOrNull() as? String ?: return null
    val path = "$dir/$fileName"
    val ok = (content as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)
    if (ok) placeInWords(path) else null
}.getOrNull()

/** Where the person finds the file at [path] in this app's Documents ([placeOnIphone]). */
private fun placeInWords(path: String): String {
    val info = platform.Foundation.NSBundle.mainBundle
    fun on(key: String): Boolean = when (val v = info.objectForInfoDictionaryKey(key)) {
        is Boolean -> v
        is platform.Foundation.NSNumber -> v.boolValue
        else -> false
    }
    return placeOnIphone(
        // Files lists the folder only with both.
        listed = on("UIFileSharingEnabled") && on("LSSupportsOpeningDocumentsInPlace"),
        device = platform.UIKit.UIDevice.currentDevice.model,
        app = info.objectForInfoDictionaryKey("CFBundleDisplayName") as? String ?: "CIRIS",
        fileName = path.substringAfterLast('/'),
    )
}

actual fun copyToClipboard(text: String): Boolean = runCatching {
    UIPasteboard.generalPasteboard.string = text
    true
}.getOrDefault(false)

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
actual fun saveFileCopy(fileName: String, mediaType: String, bytes: ByteArray): String? = runCatching {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    val dir = dirs.firstOrNull() as? String ?: return null
    val fm = platform.Foundation.NSFileManager.defaultManager
    val dot = fileName.lastIndexOf('.').takeIf { it > 0 }
    val stem = dot?.let { fileName.substring(0, it) } ?: fileName
    val ext = dot?.let { fileName.substring(it) } ?: ""
    var path = "$dir/$fileName"
    var n = 2
    while (fm.fileExistsAtPath(path)) { path = "$dir/$stem ($n)$ext"; n++ }
    val data = bytes.usePinned { pinned ->
        platform.Foundation.NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    if (data.writeToFile(path, true)) placeInWords(path) else null
}.getOrNull()

/**
 * **iOS hands a file over through the system share sheet** (CIRISClient#477).
 *
 * It is the only way a file leaves an app that keeps `UIFileSharingEnabled` off, as CIRISAgent's does because the
 * node's home (identity seeds, databases) is in Documents: [saveFileCopy] writes there, and Files then doesn't list
 * it. So the bytes are written to a directory of their own under the
 * app's TEMPORARY directory ([shareCopyDirectory], never Documents), and a
 * `UIActivityViewController` on that file is presented from the key window's
 * top-most view controller: AirDrop, Mail, Messages, Save to Files.
 *
 * The shared library presents it itself, as it does the text share sheet and
 * the document picker ([rememberTextShare], `FilePicker.ios.kt`); the host has
 * nothing to call. On iPad the sheet is a popover and is anchored to the middle
 * of the presenting view, or UIKit raises.
 */
actual fun canShareFiles(): Boolean = true

actual fun shareFile(fileName: String, mediaType: String, bytes: ByteArray): Boolean {
    val path = writeShareCopy(fileName, bytes) ?: run {
        PlatformLogger.w("DebugBundleExport", "[shareFile] the copy to share could not be written")
        return false
    }
    if (platform.Foundation.NSThread.isMainThread) return presentShareSheet(path)
    platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { presentShareSheet(path) }
    return true
}

/** Where the copy handed to the share sheet is written: the app's temporary directory, never Documents. */
internal fun shareCopyDirectory(): String = platform.Foundation.NSTemporaryDirectory().trimEnd('/') + "/ciris-share"

/**
 * Write [bytes] as [fileName] (its last path segment) under [shareCopyDirectory] and return the
 * path, or null. The copy from the share before this one is removed first, so at most one is kept;
 * the system clears the temporary directory itself.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
internal fun writeShareCopy(fileName: String, bytes: ByteArray): String? = runCatching {
    val fm = platform.Foundation.NSFileManager.defaultManager
    val dir = shareCopyDirectory()
    fm.removeItemAtPath(dir, null)
    if (!fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)) return null
    val name = fileName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "ciris-logs.zip" }
    val path = "$dir/$name"
    val data = if (bytes.isEmpty()) platform.Foundation.NSData() else bytes.usePinned { pinned ->
        platform.Foundation.NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    if (data.writeToFile(path, true)) path else null
}.getOrNull()

/** The key window of the scene in front, or the application's. */
private fun keyWindow(): platform.UIKit.UIWindow? {
    val app = platform.UIKit.UIApplication.sharedApplication
    for (scene in app.connectedScenes) {
        val windows = (scene as? platform.UIKit.UIWindowScene)?.windows ?: continue
        windows.filterIsInstance<platform.UIKit.UIWindow>().firstOrNull { it.keyWindow }?.let { return it }
    }
    return app.keyWindow
}

/** Main thread only. Presents the sheet for the file at [path] over whatever is on top. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun presentShareSheet(path: String): Boolean = runCatching {
    var top: platform.UIKit.UIViewController = keyWindow()?.rootViewController ?: run {
        PlatformLogger.w("DebugBundleExport", "[shareFile] no key window to present the share sheet from")
        return false
    }
    while (true) top = top.presentedViewController ?: break
    val sheet = platform.UIKit.UIActivityViewController(
        activityItems = listOf(platform.Foundation.NSURL.fileURLWithPath(path)),
        applicationActivities = null,
    )
    // On iPad the sheet is a popover and must be anchored, or UIKit raises.
    sheet.popoverPresentationController?.let { pop ->
        pop.sourceView = top.view
        pop.sourceRect = top.view.bounds.useContents {
            platform.CoreGraphics.CGRectMake(origin.x + size.width / 2.0, origin.y + size.height / 2.0, 0.0, 0.0)
        }
        pop.permittedArrowDirections = 0u
    }
    top.presentViewController(sheet, animated = true, completion = null)
    true
}.getOrElse {
    PlatformLogger.w("DebugBundleExport", "[shareFile] share sheet not presented: ${it::class.simpleName}: ${it.message}")
    false
}

/** A phone has no folder to open: Share is the next act. */
actual fun canRevealFiles(): Boolean = false
actual fun revealFile(path: String): Boolean = false
/** No unzip in shared iOS code; the zip itself is saved whole. */
actual fun zipTextEntry(zip: ByteArray, name: String): String? = null
