package ai.ciris.mobile.shared.platform

import android.util.Log

/**
 * Android implementation of PlatformLogger using android.util.Log for logcat output.
 * Logs are also stored in the debug buffer for UI display.
 * Respects LogConfig.minLevel for filtering.
 */
actual object PlatformLogger {
    actual fun d(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.DEBUG.priority) {
            val line = lineForLog(message)
            Log.d(tag, line)
            DebugLogBuffer.add("DEBUG", tag, line)
            KMPFileLogger.log("DEBUG", tag, line)
        }
    }

    actual fun i(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.INFO.priority) {
            val line = lineForLog(message)
            Log.i(tag, line)
            DebugLogBuffer.add("INFO", tag, line)
            KMPFileLogger.log("INFO", tag, line)
        }
    }

    actual fun w(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.WARN.priority) {
            val line = lineForLog(message)
            Log.w(tag, line)
            DebugLogBuffer.add("WARN", tag, line)
            KMPFileLogger.log("WARN", tag, line)
        }
    }

    actual fun e(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.ERROR.priority) {
            val line = lineForLog(message)
            Log.e(tag, line)
            DebugLogBuffer.add("ERROR", tag, line)
            KMPFileLogger.log("ERROR", tag, line)
        }
    }

    actual fun e(tag: String, message: String, throwable: Throwable) = e(tag, "$message\n${framesForLog(throwable).take(500)}")
}
