package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Global agent runtime mode — drives federation transport substrate posture.
 *
 * Backend source of truth: `ciris_engine/schemas/runtime/agent_mode.py`.
 * Wire format: lowercase strings ("client", "proxy", "server").
 *
 * Modes:
 *  - **CLIENT** — agent connects out to a remote node, no local data store.
 *  - **PROXY** — default. Agent runs locally with proxy-only federation surface.
 *  - **SERVER** — full node. Requires >=256 GiB free disk on the data partition.
 */
@Serializable
enum class AgentMode {
    @SerialName("client")
    CLIENT,

    @SerialName("proxy")
    PROXY,

    @SerialName("server")
    SERVER,
    ;

    /** Backend wire serialization (lowercase). */
    val wire: String get() = when (this) {
        CLIENT -> "client"
        PROXY -> "proxy"
        SERVER -> "server"
    }

    companion object {
        /** The mode a backend string names; null when it names none of the three, and no mode stands in for it. */
        fun fromWire(s: String?): AgentMode? = entries.firstOrNull { it.wire == s?.lowercase() }
    }
}

/**
 * Snapshot of agent-mode status from /v1/system/agent-mode.
 *
 * Mirrors backend `AgentModeStatus`. The disk fields drive the SERVER button's
 * eligibility gate. A member the answer didn't carry is null, never a zero or a "no" (CSD-036).
 */
data class AgentModeStatus(
    val mode: AgentMode,
    val availableDiskBytes: Long?,
    val serverMinimumDiskBytes: Long?,
    val serverEligible: Boolean?,
    val dataDir: String,
)

/**
 * Result of a PUT /v1/system/agent-mode attempt.
 *
 * The 400 INSUFFICIENT_DISK case is modeled as a typed failure rather than an
 * exception so the UI can render an actionable message inline with the mode
 * selector instead of bouncing to a generic snackbar. Every other no, and no
 * answer at all, is thrown: a no and no answer are two things to say (CSD-022).
 */
sealed class AgentModeChangeResult {
    data class Success(
        val status: AgentModeStatus,
        val requiresRestart: Boolean,
    ) : AgentModeChangeResult()

    data class InsufficientDisk(
        val availableBytes: Long,
        val requiredBytes: Long,
    ) : AgentModeChangeResult()
}
