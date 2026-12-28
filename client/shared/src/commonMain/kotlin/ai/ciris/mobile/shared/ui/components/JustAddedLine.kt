package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.fillMaxWidth
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark

/**
 * On a device that has just joined its person's others: calls don't ring here yet (CSD-110 section 2.4). The others'
 * devices learn of a new one after about a minute (measured on servers 0.7.8 and 0.7.9). Gone [lasts] after [since].
 */
@Composable
fun JustAddedLine(since: TimeMark?, lasts: Duration = 2.minutes) {
    var over by remember(since) { mutableStateOf(since == null || since.elapsedNow() >= lasts) }
    LaunchedEffect(since) {
        if (since == null) return@LaunchedEffect
        delay(lasts - since.elapsedNow())
        over = true
    }
    if (over) return
    val said = localizedString("mobile.chats_calls_soon")
    Text(said, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.fillMaxWidth().testable("txt_chats_calls_soon", said))
}
