package ai.ciris.mobile.shared.platform

/** A phone or a browser cannot start the agent's upgrade: the screen shows the command instead. */
actual fun runUpgrade(argv: List<String>): Boolean = false
