package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeHealth

/**
 * What one read says of an AI assistant that was asked to stop (CSD-145 section 2.1, where each answer has its place in
 * the server's and the assistant's source). Only [NOBODY] leads to "stopped", and only over [STOP_REFUSALS_APART_MS].
 */
internal enum class StopEvidence {
    /** It answers, so it runs. */
    ANSWERS,

    /** It says that it is shutting down: it is ending, and hasn't ended. */
    ENDING,

    /** Nobody is there: the connection was refused, or the device says that it can't reach its assistant. */
    NOBODY,

    /** Nothing can be told from it. Never a sign of a stop, nor that it runs. */
    NOTHING,
}

/**
 * How far apart the first and the last of the reads that found nobody lie before the assistant is said to have stopped.
 * An embedded device closes its port before the assistant's process ends: up to 2.1 s before, measured on a fast computer
 * (assistant 3.1.2, device 0.7.8; CSD-145 section 2.1). A small one is slower, so more than twice that.
 */
internal const val STOP_REFUSALS_APART_MS = 5_000L

/** How long an answer of its own is waited out before it counts for "still running": a slow device's port refuses late. */
internal const val STOP_ASKED_FOR_MS = 20_000L

/**
 * Asks until it is known, or until [within] has passed. Stopped: every read over [apart] found nobody. One that is
 * answered, or tells nothing, begins that anew. While it isn't settled whether somebody is there, the time is given.
 */
internal suspend fun whatBecameOfTheStop(
    within: Long,
    every: Long,
    apart: Long,
    now: () -> Long = { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() },
    ask: suspend () -> StopEvidence,
): StopOutcome {
    var nobodySince: Long? = null
    val deadline = now() + within
    while (true) {
        val asked = now()
        val found = ask()
        if (found == StopEvidence.NOBODY) {
            val since = nobodySince
            // From the end of the first such read to the beginning of this one: a slow read counts for nothing.
            if (since == null) nobodySince = now() else if (asked - since >= apart) return StopOutcome.STOPPED
        } else {
            nobodySince = null
            if (now() >= deadline) return when (found) {
                StopEvidence.ANSWERS -> StopOutcome.STILL_RUNNING
                StopEvidence.ENDING -> StopOutcome.STILL_ENDING
                else -> StopOutcome.UNCLEAR
            }
        }
        kotlinx.coroutines.delay(every)
    }
}

/**
 * What the device's health says. Null: it couldn't read its assistant's, which it also says of one that answers with an
 * error or takes over three seconds, so the assistant itself has to be asked through it.
 */
internal fun evidenceOf(h: NodeHealth): StopEvidence? = when {
    h.agentFolded && !h.agentReachable -> null
    h.cognitiveState.equals("SHUTDOWN", ignoreCase = true) -> StopEvidence.ENDING
    h.agentReachable || h.cognitiveState != null || h.role == "agent" -> StopEvidence.ANSWERS
    // A device that says nothing of an assistant.
    else -> StopEvidence.NOTHING
}

/** A read that failed. Of the answers only the device's own word for a missing assistant counts; a status alone never does. */
internal fun evidenceOf(e: Throwable): StopEvidence = when {
    e is AnsweredError -> if (e.status == 502 && e.refusal.reasonId == AGENT_NOT_ANSWERING) StopEvidence.NOBODY else StopEvidence.NOTHING
    e.isRefusedConnection() -> StopEvidence.NOBODY
    else -> StopEvidence.NOTHING
}

private const val AGENT_NOT_ANSWERING = "proxy.agent_not_answering"

/** Nothing listens there. In words, because each platform has its own exception for it; on iOS it is NSURLError -1004. */
private fun Throwable.isRefusedConnection(): Boolean = generateSequence(this) { it.cause }.take(6).any { t ->
    val said = t.message ?: return@any false
    REFUSED.any { said.contains(it, ignoreCase = true) }
}

private val REFUSED = listOf("connection refused", "ECONNREFUSED", "Code=-1004")
