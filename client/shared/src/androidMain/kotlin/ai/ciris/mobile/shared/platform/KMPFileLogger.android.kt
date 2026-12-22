package ai.ciris.mobile.shared.platform

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

actual fun appendToFile(path: String, text: String) {
    File(path).appendText(text)
}

actual fun getFileSize(path: String): Long {
    val f = File(path)
    return if (f.exists()) f.length() else 0L
}

actual fun deleteFile(path: String) {
    File(path).delete()
}

actual fun renameFile(from: String, to: String) {
    File(from).renameTo(File(to))
}

actual fun ensureDirectoryExists(path: String) {
    File(path).mkdirs()
}

actual fun getCurrentTimestamp(): String {
    return SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}

// The home is set by CirisVerify.setup, the first thing the application does, and made here if it is not there yet.
actual fun getKMPLogDir(): String =
    androidLogDir(EnvFileUpdater.getCirisHome()?.path, androidAppFilesDir()?.path)

actual fun reportLogFileFailure(message: String) {
    // android.util.Log, not PlatformLogger: that one writes to the file that cannot be written.
    android.util.Log.e("KMPFileLogger", message)
}
