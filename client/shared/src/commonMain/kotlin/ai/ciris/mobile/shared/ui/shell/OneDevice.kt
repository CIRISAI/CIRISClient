package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CompletableDeferred

/**
 * ONE DEVICE ANSWERS (CSD-084 section 2.0): everything the app shows and does goes to the device it is connected to, but for
 * the pages about the device in the person's hand. Where the app stands, for those pages.
 */
sealed interface InHand {
    /** The app is connected to the device in the person's hand. */
    data object Connected : InHand

    /** It is connected to another one, called [name]; [back] connects to this one again. */
    class Elsewhere(val name: String, val back: () -> Unit) : InHand

    /** In a browser there is no device in hand: the page's address is somebody's server. */
    data object Browser : InHand
}

/** [page], which is about the device in the person's hand. Connected to another, or in a browser, it says so in the page's place. */
@Composable
fun OfThisDevice(where: InHand, page: @Composable () -> Unit) {
    if (where == InHand.Connected) return page()
    Column(Modifier.fillMaxSize().testableVerticalScroll().padding(16.dp)) { ThisDeviceOnly(where) }
}

/**
 * While the app is connected to another device: which one, on every page, under the top line (CSD-149 section 2.1, 3). It is as low
 * as its words at the person's text size and never less than 32 dp, and the whole of its width takes the press.
 */
@Composable
fun DeviceInUse(name: String, onOpen: () -> Unit) {
    val t = CirisTheme.tokens
    val says = localizedString("mobile.device_in_use", "name", name)
    Row(
        modifier = Modifier.fillMaxWidth().background(t.brand.copy(alpha = 0.10f).compositeOver(t.ground))
            .testableClickable("txt_shell_device", says) { onOpen() }
            .heightIn(min = 32.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Glyph(GlyphName.DEVICES, tint = t.brand, size = 16.dp)
        Text(says, style = CirisTheme.type.body, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** The sentence, and the way back where there is one. Nothing while the app is connected to this device. */
@Composable
fun ThisDeviceOnly(where: InHand, says: String? = null) {
    val text = says ?: when (where) {
        InHand.Connected -> return
        is InHand.Elsewhere -> localizedString("mobile.this_device_only", "name", where.name)
        InHand.Browser -> localizedString("mobile.this_device_only_browser")
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text, style = CirisTheme.type.body, color = CirisTheme.tokens.ink,
            modifier = Modifier.testable(if (says == null) "txt_this_device_only" else "note_accord_elsewhere", text),
        )
        if (where is InHand.Elsewhere) CirisButton(localizedString("mobile.this_device_only_back"), tag = "btn_this_device_only_back", onClick = where.back)
    }
}

/** What a switch to [name] would end: the [call] this device is in, and what is [typed] and not sent. [answer] waits for the person. */
class Leaving(val name: String, val call: Boolean, val typed: Boolean, val answer: CompletableDeferred<Boolean> = CompletableDeferred())

/** One question, which names what applies. */
@Composable
fun ConnectLeaves(asked: Leaving) {
    val ends = ConfirmFact(localizedString("mobile.connect_ends_label"), localizedString("mobile.connect_ends"))
    val lost = ConfirmFact(localizedString("mobile.connect_lost_label"), localizedString("mobile.connect_lost"))
    val next = ConfirmFact(localizedString("mobile.connect_next_label"), localizedString("mobile.connect_next", "name", asked.name))
    ConfirmSheet(
        title = localizedString("mobile.connect_ask_title", "name", asked.name),
        facts = if (asked.call && asked.typed) listOf(ends, lost, next) else if (asked.call) listOf(ends, next) else listOf(lost, next),
        confirmLabel = localizedString("mobile.server_connect_button"),
        onConfirm = { asked.answer.complete(true) },
        onDismiss = { asked.answer.complete(false) },
        tagPrefix = "connect_leaves",
        allowTwoFacts = true,
    )
}
