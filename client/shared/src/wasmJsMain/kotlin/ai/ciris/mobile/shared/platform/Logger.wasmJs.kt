package ai.ciris.mobile.shared.platform

actual object PlatformLogger {
    actual fun d(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.DEBUG.priority) println("[D][$tag] ${lineForLog(message)}")
    }
    actual fun i(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.INFO.priority) println("[I][$tag] ${lineForLog(message)}")
    }
    actual fun w(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.WARN.priority) println("[W][$tag] ${lineForLog(message)}")
    }
    actual fun e(tag: String, message: String) {
        if (LogConfig.minLevel.priority <= LogLevel.ERROR.priority) println("[E][$tag] ${lineForLog(message)}")
    }
    actual fun e(tag: String, message: String, throwable: Throwable) = e(tag, "$message\n${framesForLog(throwable).take(500)}")
}
