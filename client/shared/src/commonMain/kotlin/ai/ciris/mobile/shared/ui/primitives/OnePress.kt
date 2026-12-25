package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

/**
 * A row with a tick box, a switch or a radio button in it is one control: the row takes the press, and the box in it has
 * none (`onCheckedChange = null`, with `minimumInteractiveComponentSize()` so that it keeps its place). With a press of its
 * own, a keyboard stopped twice on the same choice and a screen reader read it as two. The box then tells a screen reader
 * nothing either, so the row says what it shows.
 */
internal fun Modifier.saysTicked(ticked: Boolean, role: Role = Role.Checkbox): Modifier = semantics {
    this.role = role
    toggleableState = ToggleableState(ticked)
}

/** [saysTicked] for a radio button: one of several, and whether it is the one. */
internal fun Modifier.saysChosen(chosen: Boolean): Modifier = semantics {
    role = Role.RadioButton
    selected = chosen
}
