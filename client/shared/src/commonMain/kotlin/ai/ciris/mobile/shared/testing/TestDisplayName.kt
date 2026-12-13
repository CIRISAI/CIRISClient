package ai.ciris.mobile.shared.testing

import androidx.compose.runtime.mutableStateOf

/**
 * THE NAME THE APP SHOWS FOR ITS OWNER, IN TEST MODE ONLY (the harness's `display_name` part, for marketing scenes).
 *
 * Eric's ruling: the label that marks a CI device on the network record (`qa-<run>-<platform>-<device>`) stays;
 * only what the app SHOWS changes. So this is a display override and nothing else:
 *
 *   - it is never sent to the node: nothing that writes (`PUT /v1/self/name`, OwnNameSync, the rename's draft)
 *     reads it; they read [ai.ciris.mobile.shared.ceg.PersonNames.ownOf] and the view model's own state, which
 *     this does not touch;
 *   - it is never stored: it lives in memory, and a restart forgets it;
 *   - it is set only through [apply] with test mode on, and read through [shown], which also asks test mode, so a
 *     value can neither be set nor shown outside it.
 *
 * Read where the owner's own name is DRAWN: the identity block's name line, and [ai.ciris.mobile.shared.ceg.personName]
 * for the owner's own key.
 */
object TestDisplayName {
    /** The longest name taken. A display name is a few words. */
    const val MAX_CHARS = 80

    private val override = mutableStateOf<String?>(null)

    /**
     * Set (or, with a blank [name], clear) the shown name. Refused, with nothing changed, outside test mode or for
     * a name that is too long or holds a control character. Returns the refusal's id, or null when applied.
     */
    fun apply(name: String?, testMode: Boolean = ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()): String? {
        if (!testMode) return "not_test_mode: a display name is shown in test mode only"
        val n = name?.trim().orEmpty()
        if (n.length > MAX_CHARS) return "too_long: at most $MAX_CHARS characters"
        if (n.any { it.isISOControl() }) return "not_a_name: no control characters"
        override.value = n.ifEmpty { null }
        return null
    }

    /** The name to draw in place of [real]: the override in test mode, else [real] unchanged. */
    fun shown(real: String?, testMode: Boolean = ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()): String? =
        if (testMode) override.value ?: real else real

    /** The override in force, for /state (null when none). */
    fun current(testMode: Boolean = ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()): String? =
        if (testMode) override.value else null

    /** Forget it (tests). */
    internal fun reset() {
        override.value = null
    }
}
