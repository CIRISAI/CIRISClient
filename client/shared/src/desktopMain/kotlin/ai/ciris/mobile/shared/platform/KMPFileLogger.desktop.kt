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

actual fun getKMPLogDir(): String = kmpLogDir(System.getenv("CIRIS_HOME"), System.getProperty("user.home"))

/**
 * Where this install's app log is kept: `<home>/logs`, the home being `CIRIS_HOME`, else `~/ciris`, the rule the
 * rest of the desktop uses (`UiHeartbeat.defaultHome`, `DesktopSecureScope.home`). It used to be `~/ciris/logs`
 * whatever `CIRIS_HOME` said, so an app started on another home wrote into the default install's log
 * (CIRISClient#567).
 */
internal fun kmpLogDir(cirisHome: String?, userHome: String?): String {
    val home = cirisHome?.takeIf { it.isNotBlank() } ?: "${userHome ?: "/tmp"}/ciris"
    return "${home.trimEnd('/')}/logs"
}

actual fun reportLogFileFailure(message: String) {
    System.err.println("[KMPFileLogger] $message")
}
