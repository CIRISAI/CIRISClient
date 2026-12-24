package ai.ciris.mobile.shared.ui.screens

/** A device without a memory graph, or without a memory of that id: a fact about it, and no read that failed. */
private val NOT_HERE = setOf("memory.no_graph_backend", "memory.node_not_found")

/**
 * Why a read of the memory graph brought no answer, as the memory cards name it (CSD-027, CSD-028). Every device serves
 * these routes, so a 404 that gives no reason is a read that failed.
 */
internal fun memoryFailure(e: Throwable): ReadFailure {
    val failure = ReadFailure.of(e).servedEverywhere()
    val because = (failure as? ReadFailure.Refused)?.textKey ?: (failure as? ReadFailure.Failed)?.because
    return if (because in NOT_HERE) ReadFailure.NotOnThisNode(failure.detail, because) else failure
}

/** The word the block's tag carries for it. A graph the device itself could not read is `unknown`: nobody knows what it holds. */
internal fun memoryFailureWord(failure: ReadFailure): String =
    if (failure is ReadFailure.Failed && failure.because == "memory.graph_unreadable") "unknown" else failure.stateWord()
