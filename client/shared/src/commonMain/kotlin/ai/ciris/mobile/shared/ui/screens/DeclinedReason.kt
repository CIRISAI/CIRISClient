package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.localizedString
import androidx.compose.runtime.Composable

/** Why an act was declined, for the sentence that says so: the bundle's words, else the device's own, else that none was given. */
@Composable
internal fun declinedReason(e: Throwable): String {
    val none = localizedString("partnership_queue.reason_none")
    val words = LocalLocalization.current ?: return none
    return declinedBecause(e) { words.getString(it) } ?: none
}
