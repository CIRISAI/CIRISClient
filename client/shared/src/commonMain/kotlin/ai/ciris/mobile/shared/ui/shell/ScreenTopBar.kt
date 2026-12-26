package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.primitives.wholeWords
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Where a hosted screen's title goes.
 *
 * The shell knows which CARD is open; only the screen knows which STEP of
 * itself is showing ("Preview", "Security Report", "Step 2 — fetch"), and
 * several screens live under a surface that is not their own name at all —
 * every federation leaf is filed under the Global Commons hub, a chat under
 * Contacts, and the Add Federation ID flow under nothing. Titling from the
 * card was therefore wrong exactly where the name mattered most. The screen
 * keeps authoring its title; the shell draws it, once.
 */
val LocalShellCardTitle = staticCompositionLocalOf<MutableState<(@Composable () -> Unit)?>?> { null }

/** A page's whole top line, for the shell to draw as its own ([ScreenTopBar] `oneLine`): the name with the line under it, and the page's controls. */
class ShellOneLine(val title: @Composable () -> Unit, val actions: @Composable RowScope.() -> Unit)

/**
 * Where a page puts its [ShellOneLine], on a window with the bottom bar. Null where the shell draws its lines apart: on a
 * wide window there is room, and before the shell there is none.
 */
val LocalShellOneLine = staticCompositionLocalOf<MutableState<ShellOneLine?>?> { null }

/** The shell's holder for whatever title the hosted screen publishes. */
@Composable
fun rememberShellCardTitleSlot(): MutableState<(@Composable () -> Unit)?> =
    remember { mutableStateOf<(@Composable () -> Unit)?>(null) }

/**
 * A screen's own top bar — drawn in full only where the screen is the whole
 * window.
 *
 * ONE TOP BAR. Inside the circles shell the frame already carries the circle,
 * its governance line, Stop everything, the tab strip, the card's name and the
 * one back arrow. A screen that draws a second bar in there repeats the title,
 * offers a second back with different behaviour, and pushes the content down by
 * 64dp for nothing — which is what "Settings has two top bars" looked like.
 *
 * So inside the shell this renders what the shell CANNOT know:
 *
 *  - [actions] — refresh, add, filter, the node switcher: the screen's own
 *    verbs, carrying test tags the platform gates drive. They take the shell's
 *    ink as their content colour, because the primary-filled Material bar they
 *    were coloured against is not there any more.
 *  - [flowNavigationIcon] — a step back INSIDE this screen (Preview → Editor,
 *    fetch → peer picker). The shell's arrow leaves the screen altogether, so
 *    it cannot stand in for this one; a screen with such a step says so here
 *    and the control always renders.
 *  - [title] — published to the shell's card header, so the step's own name is
 *    what a person reads.
 *
 * [navigationIcon] is the screen's TOP-LEVEL back, and that one the shell owns.
 * It is dropped here, because two arrows meaning different things in the same
 * corner is the confusion this frame exists to end.
 *
 * Outside the shell — the pre-login flows, a full-window screen — this is
 * [GrowingTopBar]: Material's bar, as high as its title needs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    flowNavigationIcon: (@Composable () -> Unit)? = null,
    /** An open chat on a phone (CSD-149 §2.1): back, the name, the controls and the stop share one line instead of three. */
    oneLine: Boolean = false,
) {
    val line = if (oneLine && LocalInsideShell.current) LocalShellOneLine.current else null
    if (line != null) {
        DisposableEffect(title, actions) {
            val mine = ShellOneLine(title, actions)
            line.value = mine
            onDispose { if (line.value === mine) line.value = null }
        }
        return
    }
    if (LocalInsideShell.current) {
        val slot = LocalShellCardTitle.current
        if (slot != null) {
            DisposableEffect(title) {
                slot.value = title
                onDispose { slot.value = null }
            }
        }
        CompositionLocalProvider(LocalContentColor provides CirisTheme.tokens.ink) {
            Row(
                modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                flowNavigationIcon?.invoke()
                BarControls(Modifier.fillMaxWidth(), actions)
            }
        }
        return
    }
    GrowingTopBar(
        title = title,
        modifier = modifier,
        navigationIcon = { flowNavigationIcon?.invoke() ?: navigationIcon() },
        actions = actions,
        colors = colors,
    )
}

/** Material's small top app bar in numbers: what a bar measures while its title fits it. */
private val BAR_HEIGHT = 64.dp
private val BAR_SIDE = 4.dp
private val BAR_TITLE_INSET = 12.dp

/**
 * Material's small top app bar, except that it is as high as its title needs. Material's is 64 dp whatever stands in it,
 * so a title on two lines at a larger text size was cut, and a line under it was gone. A title that fits Material's bar is
 * the same picture here.
 *
 * The title stands beside the controls while no word of it breaks there, and has a line of its own under them where one
 * would: with large text on a phone the controls leave it a third of the window. The controls stay where they are and as
 * large as they are.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GrowingTopBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
) {
    Surface(modifier = modifier, color = colors.containerColor) {
        Layout(
            content = {
                Box(Modifier.padding(start = BAR_SIDE)) {
                    CompositionLocalProvider(LocalContentColor provides colors.navigationIconContentColor, content = navigationIcon)
                }
                Box(Modifier.padding(end = BAR_SIDE)) {
                    CompositionLocalProvider(LocalContentColor provides colors.actionIconContentColor) { BarControls(actions = actions) }
                }
                Box(Modifier.padding(horizontal = BAR_SIDE).wholeWords()) {
                    CompositionLocalProvider(LocalContentColor provides colors.titleContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
                    }
                }
            },
            modifier = Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets),
        ) { (backArea, controlArea, titleArea), constraints ->
            val width = constraints.maxWidth
            val side = BAR_SIDE.roundToPx()
            val back = backArea.measure(Constraints(maxWidth = width))
            val controls = controlArea.measure(Constraints(maxWidth = width - back.width))
            val band = maxOf(BAR_HEIGHT.roundToPx(), back.height, controls.height)
            val start = maxOf(BAR_TITLE_INSET.roundToPx(), back.width)
            val beside = width - start - controls.width
            // Alone in the bar, a title has nothing to stand under.
            val alone = back.width <= side && controls.width <= side
            val besideThem = alone || titleArea.minIntrinsicWidth(Constraints.Infinity) <= beside
            val inset = if (besideThem) start else BAR_TITLE_INSET.roundToPx()
            val words = titleArea.measure(Constraints(maxWidth = (if (besideThem) beside else width - 2 * inset).coerceAtLeast(0)))
            val top = when {
                !besideThem -> band
                words.height + 2 * side <= band -> (band - words.height) / 2
                else -> side
            }
            layout(width, if (words.height == 0) band else maxOf(band, top + words.height + side)) {
                back.placeRelative(0, (band - back.height) / 2)
                controls.placeRelative(width - controls.width, (band - controls.height) / 2)
                words.placeRelative(inset, top)
            }
        }
    }
}

/**
 * A bar's controls, from the right: beside each other, and on a second line where the window has no room for all of them.
 * A row gives what is left to its last control, so on a phone the one at the edge was a few pixels wide.
 */
@Composable
internal fun BarControls(modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit) =
    Layout({ BarControlsScope.actions() }, modifier) { controls, constraints ->
        val lines = mutableListOf<MutableList<Placeable>>()
        var room = 0
        for (control in controls) {
            val placeable = control.measure(Constraints(maxWidth = constraints.maxWidth))
            if (lines.isEmpty() || placeable.width > room) {
                lines += mutableListOf<Placeable>()
                room = constraints.maxWidth
            }
            lines.last() += placeable
            room -= placeable.width
        }
        val widths = lines.map { line -> line.sumOf { it.width } }
        val heights = lines.map { line -> line.maxOf { it.height } }
        val width = maxOf(constraints.minWidth, widths.maxOrNull() ?: 0)
        layout(width, heights.sum()) {
            var y = 0
            lines.forEachIndexed { at, line ->
                var x = width - widths[at]
                for (control in line) {
                    control.placeRelative(x, y + (heights[at] - control.height) / 2)
                    x += control.width
                }
                y += heights[at]
            }
        }
    }

/** The controls are written for a row; here each has its own size, in the middle of its line. */
private object BarControlsScope : RowScope {
    override fun Modifier.weight(weight: Float, fill: Boolean): Modifier = this
    override fun Modifier.align(alignment: Alignment.Vertical): Modifier = this
    override fun Modifier.alignBy(alignmentLine: HorizontalAlignmentLine): Modifier = this
    override fun Modifier.alignByBaseline(): Modifier = this
    override fun Modifier.alignBy(alignmentLineBlock: (Measured) -> Int): Modifier = this
}
