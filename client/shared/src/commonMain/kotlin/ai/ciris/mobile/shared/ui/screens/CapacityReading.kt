package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CapacityData

/**
 * What the one capacity read (`GET /v1/my-data/capacity?scope=both`) holds, for the page that draws its numbers (CSD-004,
 * CSD-044): as sent, or not there. Nothing here is worked out by this app; the cell drawing keeps its own clamped copy
 * (`graph/CellVizState.kt`).
 */
sealed interface CapacityReading {
    /** Nothing asked yet. */
    data object Idle : CapacityReading

    /** Asked, no answer yet. */
    data object Loading : CapacityReading

    /** No answer arrived, or the answer was no. */
    data class NotRead(val failure: ReadFailure) : CapacityReading

    /** The AI assistant answered, with its own score beside whatever else it holds. */
    sealed interface Answered : CapacityReading {
        val localScore: Double?
    }

    /** The AI assistant got no reading from the scoring service and sent its own score in every slot (`local_fallback`). */
    data class OwnScoreOnly(override val localScore: Double?) : Answered

    /** The scoring service's reading for the AI assistants of one [template], which the answer names (`both`). */
    data class Scored(
        val composite: Double,
        val fragilityIndex: Double?,
        val category: String?,
        val c: Double,
        val iInt: Double,
        val r: Double,
        val iInc: Double,
        val s: Double,
        override val localScore: Double?,
        /** The answer's `agent_name`: not always this AI assistant's own template. Null when it names none. */
        val template: String?,
    ) : Answered
}

/**
 * Whose numbers an answer carries is for the answer to say (`metadata.scope`): the fallback has the shape of a full reading,
 * five factors of one number. An answer that says neither is no reading of either.
 */
internal fun capacityReading(data: CapacityData): CapacityReading = when (data.scope) {
    "both" -> CapacityReading.Scored(
        composite = data.compositeScore,
        fragilityIndex = data.fragilityIndex,
        category = data.category,
        c = data.c,
        iInt = data.iInt,
        r = data.r,
        iInc = data.iInc,
        s = data.s,
        localScore = data.localScore,
        template = data.agentName.takeIf { it.isNotBlank() },
    )
    "local_fallback" -> CapacityReading.OwnScoreOnly(data.localScore)
    else -> CapacityReading.NotRead(ReadFailure.Failed(null))
}

/** The word the reading's state tag carries (CSD-004's `reading`). */
internal fun CapacityReading.stateWord(): String = when (this) {
    CapacityReading.Idle -> "idle"
    CapacityReading.Loading -> "loading"
    is CapacityReading.NotRead -> failure.stateWord()
    is CapacityReading.OwnScoreOnly -> "unknown"
    is CapacityReading.Scored -> "populated"
}

/** One number of the scoring service as drawn: its value only while that reading is held, "—" otherwise (CSD/5 L4). */
internal fun CapacityReading.scored(pick: (CapacityReading.Scored) -> Double): String =
    (this as? CapacityReading.Scored)?.let { scoreWord(pick(it)) } ?: NOT_READ

/** A score as sent, to two decimals. Scores are signed (CC 3.1.8.1), so one below zero is drawn below zero, not as 0.00. */
internal fun scoreWord(value: Double): String = decimalWord(value, 2)
