package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

/**
 * No word broken in two. Where a word is wider than its place, a text is cut inside it ("Vertrauensgrap", "h"): with
 * larger text on a phone that is every other title. The content is then drawn smaller, by what its longest word needs, but
 * never smaller than it is at normal text size. What fits is not touched.
 */
internal fun Modifier.wholeWords(): Modifier = layout { measurable, constraints ->
    val room = constraints.maxWidth
    val longest = if (constraints.hasBoundedWidth) measurable.minIntrinsicWidth(Constraints.Infinity) else 0
    // Of a title's size, not of the scale: Android enlarges large text by less than small text.
    val normal = minOf(1f, 20.dp.toPx() / 20.sp.toPx())
    val size = if (longest <= room) 1f else maxOf(room.toFloat() / longest, normal)
    if (size == 1f) {
        val whole = measurable.measure(constraints)
        layout(whole.width, whole.height) { whole.place(0, 0) }
    } else {
        // Laid out in a place that much wider, and drawn that much smaller. Rounded up: one pixel too few breaks the word.
        val wide = minOf(ceil(room / size).toInt(), longest)
        val whole = measurable.measure(Constraints(minWidth = (constraints.minWidth / size).toInt().coerceAtMost(wide), maxWidth = wide))
        layout((whole.width * size).toInt().coerceAtMost(room), ceil(whole.height * size).toInt()) {
            whole.placeWithLayer(0, 0) {
                scaleX = size
                scaleY = size
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/**
 * Tiles of one size beside each other, as many in a row as hold their longest word whole: four numbers in one row where the
 * window has the room, two and two on a phone, one under the other with very large text.
 */
@Composable
internal fun WholeWordTiles(gap: Dp, modifier: Modifier = Modifier, tiles: @Composable () -> Unit) =
    Layout(tiles, modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        val count = measurables.size
        val longest = measurables.maxOfOrNull { it.minIntrinsicWidth(Constraints.Infinity) } ?: 0
        fun width(inRow: Int) = (constraints.maxWidth - space * (inRow - 1)) / inRow
        // Not three and one: a tile alone under a full row looks like something else.
        val inRow = (count downTo 2).firstOrNull { (it == 2 || count % it != 1) && width(it) >= longest } ?: 1
        val rows = measurables.chunked(inRow).map { row ->
            val height = row.maxOf { it.maxIntrinsicHeight(width(inRow)) }
            row.map { it.measure(Constraints(minWidth = width(inRow), maxWidth = width(inRow), minHeight = height)) }
        }
        val heights = rows.map { row -> row.maxOf { it.height } }
        layout(constraints.maxWidth, heights.sum() + space * (rows.size - 1).coerceAtLeast(0)) {
            var y = 0
            rows.forEachIndexed { at, row ->
                row.forEachIndexed { i, tile -> tile.placeRelative(i * (width(inRow) + space), y) }
                y += heights[at] + space
            }
        }
    }
