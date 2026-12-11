package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE · ReviewLine (an ItemRow, CSD/5 prefix `row`, keyed, slot `act`)
 * — one line of the last step: what was asked, what the answer is, and a
 * Change that goes back to it.
 *
 * Tags, from [tag] (`row_<surface>_<instance>`) and [key] (which answer): the
 * line `tag.key` (value: the answer), Change `tag__act.key`. Pass
 * [onChange] null to draw the answer with no Change (while applying).
 */
@Composable
fun ReviewLine(
    tag: String,
    key: String,
    label: String,
    value: String,
    onChange: (() -> Unit)?,
    modifier: Modifier = Modifier,
    divider: Boolean = true,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(modifier.fillMaxWidth().testable("$tag.$key", value)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label.uppercase(), style = type.label, color = t.mute)
                Text(value, style = type.body, color = t.ink)
            }
            if (onChange != null) {
                Spacer(Modifier.width(12.dp))
                CirisTextButton(localizedString("mobile.roster_fact_change"), tag = "${tag}__act.$key", onClick = onChange)
            }
        }
        if (divider) HorizontalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
    }
}

/**
 * Where one item of Apply stands. `Working` is a write in flight (CSD/5
 * `pending`); `Done` only once the node confirmed it (#365); `Failed` carries
 * the reason the person reads, and the line offers to try that item again,
 * alone.
 */
@Immutable
sealed interface ApplyStatus {
    /** Not started: an earlier item is still going. */
    data object Waiting : ApplyStatus
    data object Working : ApplyStatus
    data object Done : ApplyStatus
    data class Failed(val reason: String) : ApplyStatus
    /** Not done, on purpose or because the node does not take it yet; [reason] says which. Not a failure: no Try again. */
    data class Skipped(val reason: String) : ApplyStatus

    /** The value `/tree` carries for the line and its flag. */
    val wire: String
        get() = when (this) {
            Waiting -> "waiting"
            Working -> "pending"
            Done -> "done"
            is Failed -> "failed"
            is Skipped -> "skipped"
        }
}

/**
 * PRIMITIVE · ApplyLine (an ItemRow, prefix `row`, keyed, slots `flag` and
 * `act`) — one item of Apply and where it stands: a mark, the item, a status
 * word; a failure's reason under it and a "Try again" for that item alone.
 *
 * Tags, from [tag] and [key]: the line `tag.key` and the status
 * `tag__flag.key` (both valued `waiting` · `pending` · `done` · `failed` · `skipped`), and
 * Try again `tag__act.key`.
 */
@Composable
fun ApplyLine(
    tag: String,
    key: String,
    label: String,
    status: ApplyStatus,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val word = when (status) {
        ApplyStatus.Waiting -> localizedString("mobile.apply_waiting")
        ApplyStatus.Working -> localizedString("mobile.files_act_working")
        ApplyStatus.Done -> localizedString("mobile.common_done")
        is ApplyStatus.Failed -> localizedString("status.failed")
        is ApplyStatus.Skipped -> localizedString("mobile.apply_skipped")
    }
    Column(modifier.fillMaxWidth().testable("$tag.$key", status.wire).padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                when (status) {
                    ApplyStatus.Waiting, is ApplyStatus.Skipped -> Canvas(Modifier.size(14.dp)) {
                        drawCircle(t.hairlineStrong, radius = size.minDimension / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                    }
                    ApplyStatus.Working -> CircularProgressIndicator(color = t.brand, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    ApplyStatus.Done -> Glyph(GlyphName.CHECK, tint = t.ok, size = 18.dp)
                    is ApplyStatus.Failed -> Glyph(GlyphName.ERROR, tint = t.danger, size = 18.dp)
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                label,
                style = type.body.copy(fontWeight = if (status == ApplyStatus.Working) FontWeight.SemiBold else FontWeight.Normal),
                color = if (status == ApplyStatus.Waiting) t.dim else t.ink,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                word.uppercase(),
                style = type.label,
                color = when (status) {
                    ApplyStatus.Done -> t.ok
                    is ApplyStatus.Failed -> t.danger
                    ApplyStatus.Working -> t.brand
                    ApplyStatus.Waiting, is ApplyStatus.Skipped -> t.mute
                },
                modifier = Modifier.testable("${tag}__flag.$key", status.wire),
            )
        }
        if (status is ApplyStatus.Skipped) {
            Text(status.reason, style = type.body, color = t.dim, modifier = Modifier.padding(start = 34.dp, top = 6.dp))
        }
        if (status is ApplyStatus.Failed) {
            Column(Modifier.padding(start = 34.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(status.reason, style = type.body, color = t.dim)
                if (onRetry != null) {
                    // The button's own inset, given back, so its word lines up with the reason.
                    Box(Modifier.offset(x = (-12).dp)) {
                        CirisTextButton(localizedString("mobile.common_try_again"), tag = "${tag}__act.$key", onClick = onRetry)
                    }
                }
            }
        }
    }
}
