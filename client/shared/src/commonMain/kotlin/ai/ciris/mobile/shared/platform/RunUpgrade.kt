package ai.ciris.mobile.shared.platform

/**
 * Starts the agent's own upgrade, exactly as its health gave it (`install.upgrade_argv`,
 * CIRISAgent 2.24): that install's Python, `-m ciris_engine.cli upgrade`. It stops CIRIS
 * and starts it again afterwards, so it is started detached and this app closes with it.
 * True when it was started. Only a desktop can start a process; elsewhere false, and the
 * screen shows the command to paste instead.
 */
expect fun runUpgrade(argv: List<String>): Boolean
