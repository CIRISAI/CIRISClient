package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.screens.rowsStand
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.WaitingRequest
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Whether the person's hand is on the page right now. What comes by itself and moves the page (this line; a request at the top of
 * People) waits until nothing was pressed or scrolled for [OFF_MS]: else a press meant for one thing lands on the next.
 */
internal class Hands(private val clock: TimeSource = TimeSource.Monotonic) {
    private var down = false
    private var last: TimeMark? = null

    fun saw(pressed: Boolean) { down = pressed; last = clock.markNow() }

    fun off(): Boolean = !down && (last?.let { it.elapsedNow().inWholeMilliseconds >= OFF_MS } ?: true)

    suspend fun untilOff() { while (!off()) delay(100) }

    companion object { const val OFF_MS = 1_000L }
}

/** The shell's; a page drawn without a shell has nobody's hands on it. */
internal val LocalHands = staticCompositionLocalOf { Hands() }

/** Sees every press and scroll on what it is put on, and takes none of them. A pointer that only moves is no hand on the page. */
internal fun Modifier.watching(hands: Hands): Modifier = pointerInput(hands) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = e.changes.any { it.pressed }
            if (pressed || e.type == PointerEventType.Release || e.type == PointerEventType.Scroll) hands.saw(pressed)
        }
    }
}

/** A name somebody gave themselves, as one short line in a sentence: no line breaks, nothing that turns the sentence round, cut where it is long. */
internal fun claimInALine(name: String, most: Int = 24): String {
    val plain = name.map { c -> if (c.isWhitespace() || c.isISOControl() || c in '\u200B'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069') ' ' else c }
        .joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    val short = if (plain.length <= most) plain else plain.take(most).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }.trimEnd() + "…"
    return "\u2068$short\u2069"
}

internal object WaitingTags {
    const val LINE = "row_shell_waiting"
    const val OPEN = "btn_shell_waiting_open"
    const val PUT_AWAY = "btn_shell_waiting_put_away"
    fun count(of: String) = "txt_shell_count.$of"
}

/**
 * **What waits for the person's answer, on whatever page they are** (CSD-149 section 2.5; Eric, 2026-12-26): a line under the top bar.
 * One line for two kinds, a contact request (CSD-109) before a decision (CSD-041). A press opens the page where it is answered, and the
 * X puts it away without an answer. It is no notice of CSD-146: those are standing states, and this waits for an answer.
 */
@Composable
internal fun WaitingLine(
    /** Those not put away; empty on the page that shows them itself. */
    requests: List<WaitingRequest>,
    decisions: Boolean,
    onOpenRequests: () -> Unit,
    onOpenDecisions: () -> Unit,
    onPutAwayRequests: () -> Unit,
    onPutAwayDecisions: () -> Unit,
) {
    val any = requests.isNotEmpty() || decisions
    val hands = LocalHands.current
    var here by remember { mutableStateOf(false) }
    LaunchedEffect(any) {
        if (!any) here = false
        else { hands.untilOff(); here = true }
    }
    if (!here || !any) return
    val asks = requests.isNotEmpty()
    val words = when {
        requests.size > 1 -> localizedString("mobile.contact_requests_several")
        asks -> requests.single().claimed?.let { localizedString("mobile.contact_requests_title_named", "label", claimInALine(it)) }
            ?: localizedString("mobile.contact_requests_title_someone")
        else -> localizedString("mobile.approval_waiting")
    }
    // What stands here changes under the hand that has just pressed: for a moment the new one takes no press.
    val stands = rowsStand(asks, requests.map { it.id })
    val t = CirisTheme.tokens
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(CirisShape.card)
            .background(t.brand.copy(alpha = 0.08f).compositeOver(t.ground))
            .border(CirisShape.hairlineWidth, t.brand.copy(alpha = 0.45f).compositeOver(t.ground), CirisShape.card)
            .testable(WaitingTags.LINE, words),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f)
                .testableClickable(WaitingTags.OPEN, words, enabled = stands) { if (asks) onOpenRequests() else onOpenDecisions() }
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Glyph(if (asks) GlyphName.INVITE else GlyphName.AGENT, tint = t.brand, size = 20.dp)
            Text(words, style = CirisTheme.type.body, color = t.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        val close = localizedString("common_close")
        Box(
            Modifier.size(48.dp)
                .testableClickable(WaitingTags.PUT_AWAY, close, enabled = stands) { if (asks) onPutAwayRequests() else onPutAwayDecisions() }
                .semantics { contentDescription = close },
            contentAlignment = Alignment.Center,
        ) { Glyph(GlyphName.XMARK, tint = t.dim, size = 18.dp) }
    }
}
