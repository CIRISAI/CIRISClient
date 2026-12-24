package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.AgentMode

/** Where the AI assistant holds that the person is; [name] is null when it answered and holds no place. */
data class KeptPlace(val name: String?)

/** What the last switch of the AI assistant's network mode came to (CSD-022). It stands until the next one. */
sealed interface ModeOutcome {
    /** Stored, and in effect once the AI assistant has started again. */
    data class Saved(val mode: AgentMode) : ModeOutcome

    /** Its no to Server: too little free space where it keeps its data. */
    data class NoRoom(val availableBytes: Long, val requiredBytes: Long) : ModeOutcome

    /** Any other no, or no answer. */
    data class NotDone(val said: AssistantSaid) : ModeOutcome
}

/** A pick of [place] that was not saved; with [known] false no answer says whether it was. */
data class PlaceNotSaved(val place: String, val known: Boolean)
