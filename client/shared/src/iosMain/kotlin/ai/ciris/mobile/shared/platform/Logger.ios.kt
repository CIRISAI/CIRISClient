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
            val line = lineForLog(message)
            println("D/$tag: $line")
            systemLog(CIRIS_OSLOG_DEBUG, "D/$tag: $line")
            DebugLogBuffer.add("DEBUG", tag, line)
            KMPFileLogger.log("DEBUG", tag, line)
        }
    }

    actual fun i(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.INFO.priority) {
            val line = lineForLog(message)
            println("I/$tag: $line")
            // DEFAULT, not INFO: the unified log keeps INFO in memory only unless asked,
            // and an info line should still be there in a sysdiagnose an hour later.
            systemLog(CIRIS_OSLOG_DEFAULT, "I/$tag: $line")
            DebugLogBuffer.add("INFO", tag, line)
            KMPFileLogger.log("INFO", tag, line)
        }
    }

    actual fun w(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.WARN.priority) {
            val line = lineForLog(message)
            println("W/$tag: $line")
            systemLog(CIRIS_OSLOG_DEFAULT, "W/$tag: $line")
            DebugLogBuffer.add("WARN", tag, line)
            KMPFileLogger.log("WARN", tag, line)
        }
    }

    actual fun e(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.ERROR.priority) {
            val line = lineForLog(message)
            println("E/$tag: $line")
            systemLog(CIRIS_OSLOG_ERROR, "E/$tag: $line")
            DebugLogBuffer.add("ERROR", tag, line)
            KMPFileLogger.log("ERROR", tag, line)
        }
    }

    actual fun e(tag: String, message: String, throwable: Throwable) = e(tag, "$message\n${framesForLog(throwable).take(500)}")

    /** The unified log is one more place a line goes; it never costs the caller its log call. */
    private fun systemLog(level: Int, line: String) {
        try {
            ciris_os_log(level.toUByte(), line)
        } catch (_: Throwable) {
        }
    }
}
