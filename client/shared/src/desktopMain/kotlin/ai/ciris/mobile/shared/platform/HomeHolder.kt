package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.backend.HomeHeldBy
import java.io.File
import java.time.Instant
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * DOES ANOTHER PROCESS HAVE THIS HOME OPEN? Asked before the app starts a node of its own.
 *
 * The AI assistant carries a node inside itself. While that node changes its store after an update it answers nothing
 * and holds no port, and the lock `ciris-server` takes on a home (0.7.7) is not taken by a node inside another
 * program. A second node there would open the same store in the middle of the change. Two files in the home say who is
 * in it, each with a process that can be looked up:
 *
 *  - `run/ciris-agent.json`: the AI assistant's launcher, its pid and when it started (`ciris_engine/upgrade.py`);
 *  - `data/serving.json`: a node that serves, or ended without removing it: its pid and when it began to serve.
 *
 * A file outlives a crash and a pid is given out again, so the process must also have started when the file says.
 * Where the system does not tell when it started, a living pid counts: waiting costs less than a second node. Reads
 * only; nothing here ends a process.
 */
internal object HomeHolder {
    /** Who has a home open: which program, and its process. As text, the words for a log and an error's detail. */
    data class Holder(val by: HomeHeldBy, val pid: Long) {
        override fun toString() = (if (by == HomeHeldBy.ASSISTANT) "the AI assistant" else "another CIRIS") + " (process $pid)"
    }

    /** Who has [home] open, in words for a log and an error's detail; null when nobody is known to. */
    fun of(home: File, startOf: (Long) -> Started = ::started): String? = who(home, startOf)?.toString()

    fun who(home: File, startOf: (Long) -> Started = ::started): Holder? {
        read(File(home, "run/ciris-agent.json"))?.let { f ->
            val pid = f.number("pid")?.toLong()
            val began = f.number("started")
            if (pid != null) when (val s = startOf(pid)) {
                Started.NotRunning -> Unit
                Started.Unknown -> return Holder(HomeHeldBy.ASSISTANT, pid)
                is Started.At -> if (began == null || abs(s.epochSeconds - began) < 3.0) return Holder(HomeHeldBy.ASSISTANT, pid)
            }
        }
        read(File(home, "data/serving.json"))?.let { f ->
            val pid = f.number("pid")?.toLong()
            val served = f.text("started_at")?.let { runCatching { Instant.parse(it) }.getOrNull() }
            if (pid != null && served != null) when (val s = startOf(pid)) {
                Started.NotRunning -> Unit
                Started.Unknown -> return Holder(HomeHeldBy.ANOTHER_CIRIS, pid)
                // The process that serves began before it served; a later one with its pid did not.
                is Started.At -> if (s.epochSeconds <= served.toEpochMilli() / 1000.0 + 1.0) return Holder(HomeHeldBy.ANOTHER_CIRIS, pid)
            }
        }
        return null
    }

    sealed interface Started {
        data object NotRunning : Started
        data object Unknown : Started
        data class At(val epochSeconds: Double) : Started
    }

    private fun started(pid: Long): Started {
        val p = ProcessHandle.of(pid).orElse(null)?.takeIf { it.isAlive } ?: return Started.NotRunning
        return p.info().startInstant().map<Started> { Started.At(it.toEpochMilli() / 1000.0) }.orElse(Started.Unknown)
    }

    private fun read(f: File): JsonObject? = runCatching { Json.parseToJsonElement(f.readText()).jsonObject }.getOrNull()
    private fun JsonObject.text(k: String) = runCatching { get(k)?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonObject.number(k: String) = text(k)?.toDoubleOrNull()
}
