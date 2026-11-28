package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Which install is answering, and the one command that upgrades THAT install
 * (`GET /v1/system/health` → `install`, CIRISAgent 2.24). A machine can hold several
 * Pythons, each with its own CIRIS: on 2026-11-27 someone upgraded one while their
 * shortcut started the other. Showing these tells "out of date" from "wrong interpreter".
 * The executable, argv and command are null for a caller who is not signed in.
 */
data class InstallInfo(
    val agentVersion: String,
    val serverVersion: String?,
    val clientVersion: String?,
    val pythonVersion: String,
    val pythonExecutable: String?,
    val upgradeArgv: List<String>?,
    val upgradeCommand: String?,
) {
    companion object {
        /** From the health body, under `data` or at the top; null when there is no `install` (an agent before 2.24, or a node). */
        fun fromHealth(root: JsonObject): InstallInfo? {
            val data = root["data"] as? JsonObject ?: root
            val o = data["install"] as? JsonObject ?: return null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            return InstallInfo(
                agentVersion = str("agent_version") ?: return null,
                serverVersion = str("server_version"),
                clientVersion = str("client_version"),
                pythonVersion = str("python_version") ?: "",
                pythonExecutable = str("python_executable"),
                upgradeArgv = (o["upgrade_argv"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull }
                    ?.takeIf { it.isNotEmpty() },
                upgradeCommand = str("upgrade_command"),
            )
        }
    }
}
