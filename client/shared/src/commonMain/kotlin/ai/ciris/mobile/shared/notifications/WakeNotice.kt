package ai.ciris.mobile.shared.notifications

/**
 * **What a phone does with a wake** (CSD-155, step 2). On Android a wake comes as a data message that says so under
 * [KIND]. A gateway adds a sealed body only for an app that gave it a key to seal to, which this one does not in this
 * step: the app shows its own one notice, "Something new in CIRIS", which names nobody.
 *
 * Kept apart from Android's classes so that the rule is tested as it is.
 */
object WakeNotice {
    /** The member of a data message that says what it is, and what it says for a wake (CIRISServer `src/wake/senders.rs`). */
    const val KIND = "ciris"
    const val WAKE = "wake"

    /** This data message is a wake of CIRIS's, and not something else sent to the app's address. */
    fun isWake(data: Map<String, String>): Boolean = data[KIND] == WAKE

    /**
     * Whether the notice is shown. Not while CIRIS is in front: there the app tells what came in by itself, in the
     * chat or by its own sound, and a second notice would only repeat it.
     */
    fun shows(data: Map<String, String>, inFront: Boolean): Boolean = isWake(data) && !inFront
}
