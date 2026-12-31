package ai.ciris.mobile.shared.notifications

/**
 * **What a phone does with a wake** (CSD-155, step 2). A gateway sends a closed phone one small sealed body, the same
 * for Apple's, Google's and the open standard's service; on Android it comes as a data message under [SEALED]. The app
 * does not open it in this step: it shows its own one notice, "Something new in CIRIS", which names nobody.
 *
 * Kept apart from Android's classes so that the rule is tested as it is.
 */
object WakeNotice {
    /** The member of a data message that holds the sealed body (CIRISServer FSD/NOTIFICATIONS.md, section 5). */
    const val SEALED = "sealed"

    /** This data message is a wake of CIRIS's, and not something else sent to the app's address. */
    fun isWake(data: Map<String, String>): Boolean = !data[SEALED].isNullOrBlank()

    /**
     * Whether the notice is shown. Not while CIRIS is in front: there the app tells what came in by itself, in the
     * chat or by its own sound, and a second notice would only repeat it.
     */
    fun shows(data: Map<String, String>, inFront: Boolean): Boolean = isWake(data) && !inFront
}
