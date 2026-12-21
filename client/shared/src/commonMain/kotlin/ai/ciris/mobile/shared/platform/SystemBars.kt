package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * THE STATUS BAR'S ICONS FOLLOW THE GROUND THE APP DRAWS, NOT THE SYSTEM'S THEME (client 0.6.19).
 *
 * Android's `enableEdgeToEdge()` with no style picks the icon colour from the system's day/night setting. The startup
 * screen is navy whatever that setting is, so on a phone in light mode its icons were dark on dark; and a person who
 * chose Dark in the app on a light phone got the same on every screen. Each screen that draws its own ground says
 * which kind it is with [SystemBarIcons]; the innermost one composed wins, and the root's (CirisTheme's ground) is the
 * one left when it goes. The platform applies the answer through [PlatformSystemBarIcons].
 */
object SystemBars {
    internal class Request(dark: Boolean) {
        var dark by mutableStateOf(dark)
    }

    private val requests = mutableStateListOf<Request>()

    /** Whether the ground under the bars is dark; null when no screen has said. Read in composition, so it is observed. */
    val darkGround: Boolean? get() = requests.lastOrNull()?.dark

    internal fun push(request: Request) { requests += request }
    internal fun pop(request: Request) { requests.remove(request) }
}

/**
 * Says the ground drawn under the system bars while this is composed: [darkGround] true asks for light icons. A
 * change of [darkGround] keeps the request's place, so a root whose ground changes never covers a screen above it.
 */
@Composable
fun SystemBarIcons(darkGround: Boolean) {
    val request = remember { SystemBars.Request(darkGround) }
    SideEffect { request.dark = darkGround }
    DisposableEffect(request) {
        SystemBars.push(request)
        onDispose { SystemBars.pop(request) }
    }
}

/** Puts the icons of the platform's status and navigation bars in the colour that reads on a [darkGround]. */
@Composable
expect fun PlatformSystemBarIcons(darkGround: Boolean)
