@file:OptIn(ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.platform.oslog.CIRIS_OSLOG_DEBUG
import ai.ciris.mobile.shared.platform.oslog.CIRIS_OSLOG_DEFAULT
import ai.ciris.mobile.shared.platform.oslog.CIRIS_OSLOG_ERROR
import ai.ciris.mobile.shared.platform.oslog.ciris_os_log
import kotlinx.cinterop.ExperimentalForeignApi

/**
 * iOS PlatformLogger: every line goes to Apple's unified log (subsystem
 * `ai.ciris.mobile`, category `client`, public), to stdout, to the in-app
 * debug buffer and to the file log (kmp_app.log). Respects LogConfig.minLevel.
 *
 * The unified log is the one a device's live log reads (Console.app,
 * idevicesyslog, a sysdiagnose). `println` alone reaches it only under Xcode:
 * on Eric's iPhone (agent 3.0.10, 2026-12-15) the live log carried the Python
 * side's lines and none of the client's. NSLog cannot carry them either (its
 * varargs crash in Kotlin/Native), so they go through one C function,
 * `ciris_os_log` (src/nativeInterop/oslog/ciris_oslog.h).
 */
actual object PlatformLogger {
    actual fun d(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.DEBUG.priority) {
            println("D/$tag: $message")
            systemLog(CIRIS_OSLOG_DEBUG, "D/$tag: $message")
            DebugLogBuffer.add("DEBUG", tag, message)
            KMPFileLogger.log("DEBUG", tag, message)
        }
    }

    actual fun i(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.INFO.priority) {
            println("I/$tag: $message")
            // DEFAULT, not INFO: the unified log keeps INFO in memory only unless asked,
            // and an info line should still be there in a sysdiagnose an hour later.
            systemLog(CIRIS_OSLOG_DEFAULT, "I/$tag: $message")
            DebugLogBuffer.add("INFO", tag, message)
            KMPFileLogger.log("INFO", tag, message)
        }
    }

    actual fun w(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.WARN.priority) {
            println("W/$tag: $message")
            systemLog(CIRIS_OSLOG_DEFAULT, "W/$tag: $message")
            DebugLogBuffer.add("WARN", tag, message)
            KMPFileLogger.log("WARN", tag, message)
        }
    }

    actual fun e(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.ERROR.priority) {
            println("E/$tag: $message")
            systemLog(CIRIS_OSLOG_ERROR, "E/$tag: $message")
            DebugLogBuffer.add("ERROR", tag, message)
            KMPFileLogger.log("ERROR", tag, message)
        }
    }

    actual fun e(tag: String, message: String, throwable: Throwable) {
        if (LogConfig.minLevel.priority <= LogLevel.ERROR.priority) {
            val stackTrace = throwable.stackTraceToString().take(500)
            println("E/$tag: $message\n$stackTrace")
            systemLog(CIRIS_OSLOG_ERROR, "E/$tag: $message\n$stackTrace")
            DebugLogBuffer.add("ERROR", tag, "$message\n$stackTrace")
            KMPFileLogger.log("ERROR", tag, "$message\n$stackTrace")
        }
    }

    /** The unified log is one more place a line goes; it never costs the caller its log call. */
    private fun systemLog(level: Int, line: String) {
        try {
            ciris_os_log(level.toUByte(), line)
        } catch (_: Throwable) {
        }
    }
}
