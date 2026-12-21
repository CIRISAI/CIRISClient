package ai.ciris.mobile.shared.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * THE TWO BREAKPOINTS, AND NOTHING ELSE MOVES.
 *
 * "The phone is the design; the desktop is the phone with room." On a large
 * screen two things move and nothing is added (locked spec §1, "unfolded";
 * CSD-149 §2.1, 3):
 *
 *   ≥ 560 · field rows go two-column (label in a fixed left column)
 *   ≥ 900 · the destination bar becomes the left rail
 *
 * (A third, ≥ 700, let the old grid's seven tabs stop scrolling; it went with
 * the grid in phase 2 of CIRISClient#547.)
 *
 * Measured ONCE, at the root, from the window — not per row. A `FieldRow`
 * asks `LocalLayoutBand.current`; it never subcomposes to find out. Set by
 * [CirisTheme]; `LocalIsCompactWindow` (< 600, the drawer/overlay decision)
 * stays where it is — a different question with a different answer.
 */
enum class LayoutBand {
    PHONE, TWO_COLUMN, RAIL;

    val twoColumnFields: Boolean get() = this >= TWO_COLUMN
    val rail: Boolean get() = this >= RAIL

    companion object {
        val TWO_COLUMN_AT: Dp = 560.dp
        val RAIL_AT: Dp = 900.dp

        fun forWidth(width: Dp): LayoutBand = when {
            width >= RAIL_AT -> RAIL
            width >= TWO_COLUMN_AT -> TWO_COLUMN
            else -> PHONE
        }
    }
}

val LocalLayoutBand = staticCompositionLocalOf<LayoutBand> { LayoutBand.PHONE }

/** One measurement at the root; everything below reads the local. */
@Composable
fun LayoutBandProvider(content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val band = LayoutBand.forWidth(maxWidth)
        CompositionLocalProvider(LocalLayoutBand provides band, content = content)
    }
}
