package ai.ciris.mobile.shared.platform

/**
 * Desktop logger.
 *
 * Feeds DebugLogBuffer as well as stdout and the file log. It previously did
 * not, and Android/iOS did — so the in-app diagnostics bundle rendered an empty
 * "Recent log buffer" on desktop for the entire process lifetime, not merely
 * after a restart. The download/copy affordance was therefore useless on the
 * platform where a stuck install is hardest to inspect.
 */
actual object PlatformLogger {
    actual fun d(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.DEBUG.priority) {
            val line = lineForLog(message)
            println("[DEBUG][$tag] $line")
            DebugLogBuffer.add("DEBUG", tag, line)
            KMPFileLogger.log("DEBUG", tag, line)
        }
    }

    actual fun i(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.INFO.priority) {
            val line = lineForLog(message)
            println("[INFO][$tag] $line")
            DebugLogBuffer.add("INFO", tag, line)
            KMPFileLogger.log("INFO", tag, line)
        }
    }

    actual fun w(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.WARN.priority) {
            val line = lineForLog(message)
            println("[WARN][$tag] $line")
            DebugLogBuffer.add("WARN", tag, line)
            KMPFileLogger.log("WARN", tag, line)
        }
    }

    actual fun e(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.ERROR.priority) {
            val line = lineForLog(message)
            System.err.println("[ERROR][$tag] $line")
            DebugLogBuffer.add("ERROR", tag, line)
            KMPFileLogger.log("ERROR", tag, line)
        }
    }

    actual fun e(tag: String, message: String, throwable: Throwable) = e(tag, "$message\n${framesForLog(throwable).take(500)}")
}
