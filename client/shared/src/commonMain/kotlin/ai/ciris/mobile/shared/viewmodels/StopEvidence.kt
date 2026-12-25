package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentShedException
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeHealth
import ai.ciris.mobile.shared.backend.Ownership
import ai.ciris.mobile.shared.backend.ownershipOf
import kotlinx.serialization.SerializationException

/** What one health read says of an AI assistant that was asked to stop (CSD-145 section 2.1). */
internal enum class StopEvidence {
    /** It says itself that it has shut down. */
    SHUT_DOWN,

    /** It answers, so it runs. */
    ANSWERS,

    /** Nobody is there: the port refuses or hangs, or a device that still runs says that its assistant doesn't answer. */
    NOBODY,

    /** Nothing can be told from it: the read failed on this side, or was refused to this person. Never a sign of a stop. */
    NOTHING,
}

internal fun evidenceOf(h: NodeHealth): StopEvidence = when {
    h.cognitiveState.equals("SHUTDOWN", ignoreCase = true) -> StopEvidence.SHUT_DOWN
    h.agentFolded && !h.agentReachable -> StopEvidence.NOBODY
    else -> StopEvidence.ANSWERS
}

/** [address] is where the read went: only of this device can a silence be nobody's but the assistant's. */
internal fun evidenceOf(e: Throwable, address: String): StopEvidence = when {
    // Refused to this sign-in, or told to wait: somebody is there who says nothing of the assistant.
    e is AnsweredError -> if (e.status in SAYS_NOTHING) StopEvidence.NOTHING else StopEvidence.NOBODY
    // This app holds its own requests back for a while.
    e is AgentShedException -> StopEvidence.NOTHING
    // An answer that can't be read.
    e is SerializationException || e is IllegalArgumentException -> StopEvidence.NOTHING
    ownershipOf(address) == Ownership.OURS -> StopEvidence.NOBODY
    // To another device the network lies between: without it, or without its name, nothing is known of the other end.
    e.refusedByTheOtherEnd() -> StopEvidence.NOBODY
    else -> StopEvidence.NOTHING
}

/** 401 and 403: this sign-in. 423: held. 429: too many questions of ours. */
private val SAYS_NOTHING = setOf(401, 403, 423, 429)

private fun Throwable.refusedByTheOtherEnd(): Boolean =
    generateSequence(this) { it.cause }.take(5).any { it.message?.contains("connection refused", ignoreCase = true) == true }
