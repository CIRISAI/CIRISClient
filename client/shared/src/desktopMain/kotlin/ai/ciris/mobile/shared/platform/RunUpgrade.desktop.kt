package ai.ciris.mobile.shared.platform

/**
 * Starts `upgrade_argv` detached, its output to `$CIRIS_HOME/logs/upgrade.log` so a failed
 * upgrade leaves something to read. The agent's upgrade closes this app itself.
 */
actual fun runUpgrade(argv: List<String>): Boolean {
    if (argv.isEmpty()) return false
    return try {
        val home = System.getenv("CIRIS_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/ciris")
        val logs = java.io.File(home, "logs").apply { mkdirs() }
        val log = java.io.File(logs, "upgrade.log")
        ProcessBuilder(argv)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            .start()
        PlatformLogger.i("RunUpgrade", "started the agent's upgrade (${argv.size} args), output to ${log.path}")
        true
    } catch (e: Exception) {
        PlatformLogger.w("RunUpgrade", "could not start the upgrade: ${e::class.simpleName}: ${e.message}")
        false
    }
}
