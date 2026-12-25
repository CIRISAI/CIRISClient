package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableCombinedClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.tone
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE 3 · ItemRow — icon, title, meta, hamburger. Every list in the
 * product.
 *
 * THE HAMBURGER IS THE TEST. If a row came off the wire as a signed claim it
 * carries a [Receipt], and the receipt puts a hamburger on the row and opens
 * the same five facts on long-press. If a row has no receipt it has no
 * hamburger — it is app chrome, and a person can tell by looking. That is
 * enforced by construction: there is no way to draw the hamburger without a
 * receipt.
 *
 * The hamburger has its own drivable tag (`btn_receipt_<id>`) because a
 * long-press is not something `/click` can do.
 */
@Immutable
data class RowFlag(val text: String, val tag: String? = null, val tone: Tone = Tone.DANGER)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemRow(
    glyph: GlyphName,
    title: String,
    tag: String,
    modifier: Modifier = Modifier,
    glyphTint: Color = CirisTheme.tokens.dim,
    meta: String? = null,
    metaMono: Boolean = true,
    secondary: String? = null,
    chips: List<ChipSpec> = emptyList(),
    flags: List<RowFlag> = emptyList(),
    receipt: Receipt? = null,
    trailing: (@Composable () -> Unit)? = null,
    /**
     * Buttons under the text instead of beside it. [trailing] can take half of the row, and on a phone two worded buttons
     * would leave the text as little; under it, both keep the row's width.
     */
    controls: (@Composable () -> Unit)? = null,
    /** How many lines the title may take before it is cut. More than one only where the title is a sentence. */
    titleLines: Int = 1,
    /** Replaces the glyph in the leading tile — for a legacy ImageVector icon until every surface has a glyph. */
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onOpenReceipt: ((Receipt) -> Unit)? = null,
    /** The tag of the [secondary] line, for a card that names that line as a part of its own. */
    secondaryTag: String? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val openReceipt: (() -> Unit)? = if (receipt != null && onOpenReceipt != null) ({ onOpenReceipt(receipt) }) else null

    val shell = modifier
        .fillMaxWidth()
        .clip(CirisShape.card)
        .background(t.raised)
        .border(CirisShape.hairlineWidth, t.hairline, CirisShape.card)
    val gesture = when {
        onClick != null -> shell.testableCombinedClickable(tag, title, onLongClick = openReceipt) { onClick() }
        openReceipt != null -> shell.testable(tag, title).pointerInput(receipt) {
            detectTapGestures(onLongPress = { openReceipt() })
        }
        else -> shell.testable(tag, title)
    }

    // THE TEXT KEEPS ITS WIDTH (CIRISClient#547). A Row measures its unweighted children first, so a trailing control
    // (a circle's pill) and the chips beside the title were measured before the title, and on a phone a long circle
    // name and a chip left the title 0 px: Chats drew a two-person chat's row with no name. [RowLayout] gives the text
    // column at least [rowTextMinWidth] before the trailing parts are measured, and the title is laid out before its
    // chips, which wrap under it when the line is full.
    RowLayout(
        modifier = gesture.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        tile = {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CirisShape.card)
                    .background(glyphTint.copy(alpha = 0.12f).compositeOver(t.raised)),
                contentAlignment = Alignment.Center,
            ) {
                if (leading != null) leading() else Glyph(glyph, tint = glyphTint, size = 20.dp)
            }
        },
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        title, style = type.body, color = t.ink,
                        maxLines = titleLines, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    for (chip in chips) Box(Modifier.align(Alignment.CenterVertically)) { Chip(chip) }
                }
                if (meta != null) Text(meta, style = if (metaMono) type.signed else type.body, color = t.mute, maxLines = if (metaMono) 1 else 2, overflow = TextOverflow.Ellipsis)
                if (secondary != null) {
                    val m = if (secondaryTag != null) Modifier.testable(secondaryTag, secondary) else Modifier
                    Text(secondary, style = type.body, color = t.dim, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = m)
                }
                for (flag in flags) {
                    val m = if (flag.tag != null) Modifier.testable(flag.tag, flag.text) else Modifier
                    Text(flag.text, style = type.body, color = t.tone(flag.tone), modifier = m)
                }
                controls?.invoke()
            }
        },
        trailing = trailing,
        receipt = if (openReceipt != null) ({
            IconButton(
                onClick = openReceipt,
                modifier = Modifier.size(36.dp).testableWithHandler("btn_receipt_${receipt!!.id}") { openReceipt() },
            ) {
                Glyph(GlyphName.INFO, tint = t.mute, size = 18.dp, contentDescription = localizedString("mobile.call_path_details"))
            }
        }) else null,
    )
}

/**
 * The least width a row's text column is given before its trailing parts are measured: half the row, and never less
 * than [ROW_TEXT_MIN] (or the whole row, if the row is narrower). The trailing parts get what is left and wrap or
 * shrink inside it; the text column takes every pixel they leave.
 */
internal fun rowTextMinWidth(available: Int, floor: Int): Int =
    minOf(available, maxOf(floor, available / 2))

/** The least width of a row's text, in dp (see [rowTextMinWidth]). */
internal val ROW_TEXT_MIN = 120.dp

/**
 * The row's four parts in one line: the tile, the text column, the trailing control and the receipt button, 12 dp
 * apart and centred vertically. The text column is measured last but is guaranteed [rowTextMinWidth]: the trailing
 * parts are measured against what remains after it, so they can never take the title's width (CIRISClient#547).
 */
@Composable
private fun RowLayout(
    modifier: Modifier,
    tile: @Composable () -> Unit,
    body: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)?,
    receipt: (@Composable () -> Unit)?,
) {
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.layoutId(ROW_TILE)) { tile() }
            Box(Modifier.layoutId(ROW_BODY)) { body() }
            if (trailing != null) Box(Modifier.layoutId(ROW_END)) { trailing() }
            if (receipt != null) Box(Modifier.layoutId(ROW_END)) { receipt() }
        },
    ) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val tileP = measurables.first { it.layoutId == ROW_TILE }.measure(loose)
        val ends = measurables.filter { it.layoutId == ROW_END }
        val bodyM = measurables.first { it.layoutId == ROW_BODY }
        if (!constraints.hasBoundedWidth) {
            val endPs = ends.map { it.measure(loose) }
            val bodyP = bodyM.measure(loose)
            return@Layout place(tileP, bodyP, endPs, gap, tileP.width + gap + bodyP.width + endPs.sumOf { it.width + gap }, constraints)
        }
        val width = constraints.maxWidth
        val afterTile = (width - tileP.width - gap).coerceAtLeast(0)
        val textMin = rowTextMinWidth(afterTile, ROW_TEXT_MIN.roundToPx())
        var left = (afterTile - textMin).coerceAtLeast(0)
        val endPs = ends.map { m ->
            val room = (left - gap).coerceAtLeast(0)
            val p = m.measure(loose.copy(maxWidth = room))
            left = (left - p.width - gap).coerceAtLeast(0)
            p
        }
        val bodyWidth = (afterTile - endPs.sumOf { it.width + gap }).coerceAtLeast(0)
        val bodyP = bodyM.measure(loose.copy(minWidth = bodyWidth, maxWidth = bodyWidth))
        place(tileP, bodyP, endPs, gap, width, constraints)
    }
}

private fun MeasureScope.place(
    tile: Placeable,
    body: Placeable,
    ends: List<Placeable>,
    gap: Int,
    width: Int,
    constraints: Constraints,
): MeasureResult {
    val height = maxOf(tile.height, body.height, ends.maxOfOrNull { it.height } ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
    return layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
        var x = 0
        for (p in listOf(tile, body) + ends) {
            p.placeRelative(x, (height - p.height) / 2)
            x += p.width + gap
        }
    }
}

private const val ROW_TILE = "tile"
private const val ROW_BODY = "body"
private const val ROW_END = "end"
