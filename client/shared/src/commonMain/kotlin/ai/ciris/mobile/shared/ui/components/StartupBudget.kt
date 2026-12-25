package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.platform.getDeviceDebugInfo

/**
 * **How long to wait for a node to come back**, in seconds.
 *
 * 60s on ordinary hardware. The previous 240s was chosen as a safety net and
 * behaved as a punishment: four minutes of spinner is indistinguishable from a
 * hang, so the timeout that existed to produce a clear message instead produced
 * the longest possible ambiguity.
 *
 * Two things legitimately take longer, and both are DETECTED rather than
 * guessed at:
 *
 * - **Constrained devices.** `armeabi-v7a` / 32-bit ARM are fully supported and
 *   genuinely slower to bring a node up. They get 240s. Deciding this from the
 *   reported ABI rather than from a global default means the fast majority is
 *   not made to wait for the slow minority.
 * - **Declared maintenance.** When the node or agent says it is doing scheduled
 *   work — compaction into summaries, migrations — the wait extends and the UI
 *   shows what it is doing. A progress message is what makes a long wait
 *   tolerable; a spinner is not.
 *
 * `[OPEN]` the node does not yet expose a maintenance flag. The tiering below is
 * live for device class; the maintenance leg is wired and currently always reads
 * "not in maintenance" until that surface exists. Written this way on purpose —
 * the branch is here and honest about being unfed, rather than absent and
 * forgotten.
 */
object StartupBudget {
    const val DEFAULT_SECONDS = 60
    const val CONSTRAINED_SECONDS = 240
    const val MAINTENANCE_SECONDS = 600

    /**
     * `true` for 32-bit ARM / x86 — slower to start and fully supported. Read
     * from the platform's own device string, which already reports the ABI.
     */
    fun isConstrainedDevice(): Boolean {
        val info = runCatching { getDeviceDebugInfo() }.getOrDefault("").lowercase()
        return info.contains("armeabi-v7a") ||
            info.contains("(32-bit)") ||
            info.contains("armv7")
    }

    /** The budget for this device, before any maintenance extension. */
    fun seconds(inMaintenance: Boolean = false): Int = when {
        inMaintenance -> MAINTENANCE_SECONDS
        isConstrainedDevice() -> CONSTRAINED_SECONDS
        else -> DEFAULT_SECONDS
    }
}
