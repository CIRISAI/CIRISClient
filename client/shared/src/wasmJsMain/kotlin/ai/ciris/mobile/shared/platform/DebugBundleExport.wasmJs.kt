package ai.ciris.mobile.shared.platform

/**
 * Web: no filesystem to write to, and the clipboard API is async + permissioned,
 * so both report failure rather than pretending. The UI falls back to showing
 * the bundle inline for manual selection, which is the honest affordance here.
 */
actual fun saveDebugBundle(fileName: String, content: String): String? = null

actual fun copyToClipboard(text: String): Boolean = false

actual fun saveFileCopy(fileName: String, mediaType: String, bytes: ByteArray): String? = null

actual fun canShareFiles(): Boolean = false
actual fun shareFile(fileName: String, mediaType: String, bytes: ByteArray): Boolean = false
actual fun canRevealFiles(): Boolean = false
actual fun revealFile(path: String): Boolean = false
actual fun zipTextEntry(zip: ByteArray, name: String): String? = null
