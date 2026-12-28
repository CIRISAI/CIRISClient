package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.PlatformBackHandler
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager

/** Opens Help over the page that is drawn. Null inside the shell, where Help is a row of More. */
private val LocalOpenHelp = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Whether Help lies over the page: the starting page then stops its turn through the languages, which turns Help too. */
val LocalHelpOpen = compositionLocalOf { false }

/**
 * A page drawn without the shell, and Help over it (CSD-042 §1: from any screen, also before sign-in). The page draws
 * [HelpLink] where it has room for it. It stays composed behind Help, so nothing it was asked or told is lost, but it is
 * not placed there: no key, no press and no screen reader reaches it. Help's own back arrow or the phone's back closes
 * it again.
 *
 * [offered] is false where the shell is drawn: no [HelpLink] then. One door stands around both, so when the start ends
 * while Help is read, Help stays, and closing it leads to the app that opened behind it.
 */
@Composable
fun HelpDoor(deviceVersion: String?, offered: Boolean = true, page: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // A field that is being typed in lets go of the keyboard first.
    val openHelp = { focus.clearFocus(); open = true }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.layout { measurable, constraints ->
                val drawn = measurable.measure(constraints)
                layout(drawn.width, drawn.height) { if (!open) drawn.place(0, 0) }
            },
        ) {
            CompositionLocalProvider(LocalOpenHelp provides openHelp.takeIf { offered }, LocalHelpOpen provides open) { page() }
        }
        if (open) {
            PlatformBackHandler { open = false }
            HelpScreen(onNavigateBack = { open = false }, deviceVersion = deviceVersion)
        }
    }
}

/** "Help", on a page under a [HelpDoor]. Draws nothing where there is no door. */
@Composable
fun HelpLink(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val open = LocalOpenHelp.current ?: return
    TextButton(
        onClick = open,
        modifier = modifier.testableWithHandler("btn_help_open") { open() },
        colors = ButtonDefaults.textButtonColors(contentColor = color),
    ) { Text(localizedString("mobile.nav_help")) }
}
