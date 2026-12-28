package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.stage.Arrangement
import ai.ciris.mobile.shared.calls.stage.Place
import ai.ciris.mobile.shared.calls.stage.ShapesSeen
import ai.ciris.mobile.shared.calls.stage.Stage
import ai.ciris.mobile.shared.calls.stage.StageInput
import ai.ciris.mobile.shared.calls.stage.StageItem
import ai.ciris.mobile.shared.calls.stage.StagePage
import ai.ciris.mobile.shared.calls.stage.StageRule
import ai.ciris.mobile.shared.calls.stage.StripSide
import ai.ciris.mobile.shared.calls.stage.besideShare
import ai.ciris.mobile.shared.calls.stage.pageAfterArrow
import ai.ciris.mobile.shared.calls.stage.pair
import ai.ciris.mobile.shared.calls.stage.stage
import ai.ciris.mobile.shared.calls.stage.turned
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.InitialsCircle
import ai.ciris.mobile.shared.ui.primitives.NoticePlate
import ai.ciris.mobile.shared.ui.primitives.OverPicture
import ai.ciris.mobile.shared.ui.primitives.PlateButton
import ai.ciris.mobile.shared.ui.primitives.PlateText
import ai.ciris.mobile.shared.ui.primitives.RoundControl
import ai.ciris.mobile.shared.ui.primitives.controlWordsFit
import ai.ciris.mobile.shared.ui.primitives.controlsHeight
import ai.ciris.mobile.shared.ui.primitives.plateHeight
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.CirisThemePart
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement as Lay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * THE STAGE, DRAWN (CSD-134 §2.8). Everything here is drawn from plain values: no call, no socket and no view model.
 * [CallScreen] fills them from a real call; the pretend call of test mode fills them with as many people as it is
 * asked for, and the previews draw the same page. What is large, small and on which page is [stage]'s.
 */

/** One person's tile. */
data class StageFace(
    val id: String,
    val name: String,
    val picture: Painter? = null,
    val speaking: Boolean = false,
    /** What the tile says under the name while it is so: "Reconnecting…". Null for nothing. */
    val says: String? = null,
    /** The tag's own value: what was heard and seen of them, for the runner. */
    val value: String? = null,
    /** The stream the picture came on, for the tag of the picture. */
    val stream: String? = null,
    /** Nobody here can say who it is: [name] is "Someone in this room", and the circle has no letters of that. */
    val unnamed: Boolean = false,
)

/** A shared screen or window. */
data class StageShare(val id: String, val owner: String, val picture: Painter?, val unnamed: Boolean = false)

/** One notice as it is drawn; the order and the count are `rank(...)`'s. */
data class StageNotice(
    val tag: String,
    val text: String,
    val value: String? = null,
    val act: StageAct? = null,
)

/** A notice's one act. [note] is what a press sends, where the word alone does not say it: "Video call · Ring them". */
data class StageAct(val tag: String, val label: String, val note: String? = null, val run: () -> Unit)

/** The line under the name: its words, and the tag that says which it is. */
data class StageStatus(val tag: String, val text: String, val value: String? = null)

data class StageView(
    val title: String,
    val status: StageStatus,
    /** "Not saved": always there while the call is. Null on the way into one. */
    val saved: String?,
    val self: StageFace,
    val others: List<StageFace>,
    val shares: List<StageShare> = emptyList(),
    val pinned: String? = null,
    val speaker: String? = null,
    val arrangement: Arrangement = Arrangement.AUTO,
    val notices: List<StageNotice> = emptyList(),
    /** This device shares: what the mark says. */
    val sharing: StageNotice? = null,
    val muted: Boolean = false,
    /** Null where the call has no camera to turn on or off. */
    val cameraOff: Boolean? = false,
    val canShare: Boolean = true,
    val panel: CallPanel = CallPanel.NONE,
    val unread: Int = 0,
    /** A phone's layout: Share is in More, and the arrangement too. */
    val compact: Boolean = false,
    /** Said on every picture of a pretend call, so none is taken for a real one. */
    val preview: Boolean = false,
)

enum class CallPanel(val wire: String) { NONE("none"), CHAT("chat"), PEOPLE("people"), MORE("more"), SHARE("share") }

class StageActs(
    val back: () -> Unit = {},
    val mute: () -> Unit = {},
    val camera: () -> Unit = {},
    val leave: () -> Unit = {},
    val share: () -> Unit = {},
    val panel: (CallPanel) -> Unit = {},
    val pin: (String?) -> Unit = {},
    val arrange: (Arrangement) -> Unit = {},
    /** What is on screen now: only that is decoded. */
    val drawn: (List<StageItem>, firstPage: Int) -> Unit = { _, _ -> },
    /** Whether the stage has room for the first notice; where it has none, More lists that one too. */
    val tells: (Boolean) -> Unit = {},
)

/** The stage's ground, and its ink for what names no colour of its own: what a press draws on a control would be black. */
@Composable
private fun OnStage(modifier: Modifier, align: Alignment = Alignment.TopStart, content: @Composable BoxWithConstraintsScope.() -> Unit) =
    CompositionLocalProvider(LocalContentColor provides OverPicture.ink) {
        BoxWithConstraints(modifier.fillMaxSize().background(OverPicture.stage), contentAlignment = align, content = content)
    }

/** What a stage has room for beside its top line and its controls, which always stand. */
internal data class StageRoom(
    /** The words under the controls. */
    val words: Boolean,
    /** The notice, if there is one. */
    val notice: Boolean,
    /** The line with the pages of a grid. */
    val pages: Boolean,
)

/**
 * Nothing stands over another thing on a page too low for all of it: a panel on a small phone, a phone's keyboard, large
 * text. The words under the controls go first, then the line with the pages, and last the notice waits until there is
 * room again. [free] is the height between the top line and the page's foot; [worded] and [bare] are what the controls
 * take with their words and without them; [notice] is the least a notice is drawn in, null where there is none.
 */
internal fun stageRoom(free: Dp, worded: Dp, bare: Dp, notice: Dp?, many: Boolean): StageRoom {
    val told = if (notice == null) 0.dp else notice + 8.dp
    val tells = notice == null || free - bare >= notice
    return StageRoom(
        words = free - worded - told >= (if (many) LEAST_ROW else LEAST_FACE).dp,
        notice = tells,
        pages = free - bare - (if (tells) told else 0.dp) >= (PAGES + LEAST_FACE).dp,
    )
}

/** The least a notice is drawn in: a line of its words over what is pressed. */
private fun leastNotice(n: StageNotice, more: Boolean, text: Float): Dp =
    20.dp + 22.dp * text + if (n.act == null && !more) 0.dp else 8.dp + maxOf(48.dp, 16.dp + (if (n.act?.note == null) 22.dp else 37.dp) * text)

@Composable
fun CallStage(
    view: StageView,
    acts: StageActs,
    modifier: Modifier = Modifier,
    /** CSD-145's stop, at the end of the top line, where every other page has it. */
    stop: @Composable () -> Unit = {},
) {
    var page by remember { mutableStateOf(0) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Everyone or Focus: at the start of the controls' own row where that leaves them their place, else over them.
    val beside = 1100.dp * LocalDensity.current.fontScale
    OnStage(modifier) {
        val high = maxHeight
        val wide = maxWidth
        val short = high < 420.dp
        // The room the top line and the controls really take: they grow with the text and wrap, and no tile stands under them.
        val density = LocalDensity.current
        var topPx by remember { mutableStateOf(0) }
        var bottomPx by remember { mutableStateOf(0) }
        var linePx by remember { mutableStateOf(0) }
        // The same two without the edges the system's bars take of them, and how wide the controls' own row is.
        var headPx by remember { mutableStateOf(0) }
        var footPx by remember { mutableStateOf(0) }
        var acrossPx by remember { mutableStateOf(0) }
        val above = if (topPx == 0) TOP.dp else with(density) { topPx.toDp() }
        val below = if (bottomPx == 0) (if (short) CONTROLS_SHORT else CONTROLS).dp else with(density) { bottomPx.toDp() } + 6.dp
        // As the page really gives way to them: a panel or the keyboard under the stage has taken the lower one already.
        val notch = with(density) { (topPx - headPx).coerceAtLeast(0).toDp() }
        val ledge = with(density) { (bottomPx - footPx).coerceAtLeast(0).toDp() }
        val line = notch + if (linePx == 0) TOP.dp else with(density) { linePx.toDp() }
        // Counted from the text's size and never from what is drawn now, so nothing comes and goes in turn.
        val place = controlPlace(view, short, if (acrossPx == 0) wide else with(density) { acrossPx.toDp() })
        val least = view.notices.firstOrNull()?.let { leastNotice(it, view.notices.size > 1, density.fontScale) }
        val room = stageRoom(
            free = high - line - ledge - underControls(short),
            worded = place.high, bare = controlsHeight(place.circle), notice = least, many = view.others.size + view.shares.size > 1,
        )
        val tells by rememberUpdatedState(acts.tells)
        LaunchedEffect(room.notice) { tells(room.notice) }
        val input = StageInput(
            others = view.others.map { it.id }, self = view.self.id, shares = view.shares.map { it.id },
            pinned = view.pinned, speaker = view.speaker, arrangement = view.arrangement,
            width = maxWidth.value - 2 * EDGE, height = (high - above - below).value.coerceAtLeast(80f), page = page,
        )
        val s = stage(input)
        // A CALL OF TWO KEEPS THE SHAPES OF ITS PICTURES. From three people on a tile has the place's shape.
        val shapes = remember { ShapesSeen() }
        val shapeOf: (StageItem) -> Float? = { item ->
            val face = if (item is StageItem.Self) view.self else view.others.firstOrNull { it.id == item.id }
            val size = face?.picture?.intrinsicSize?.takeIf { it.isSpecified }
            if (item is StageItem.Share || face == null || view.others.size > 1) null else shapes.of(face.id, size?.width?.toInt(), size?.height?.toInt())
        }
        val lies = shapes.lies(wide.value, high.value)
        LaunchedEffect(s.pages) { if (page >= s.pages) page = s.pages - 1 }
        // One picture is the page: the top line and the controls stand on it.
        val fills = s.main != null && s.strip == StripSide.NONE || s.selfInCorner
        // A row of pictures too low to press shows nobody: it is not drawn, and nothing is decoded for it.
        val seen = if (fills || high - above - below >= 48.dp) s.drawn else emptyList()
        val drawn by rememberUpdatedState(acts.drawn)
        LaunchedEffect(seen.map { it.id }) { drawn(seen, if (seen.isEmpty()) 0 else s.tiles.count { it is StageItem.Person }) }
        val turn: (Int) -> Unit = { page = turned(s.page, s.pages, it) }
        // A notice leaves a grid or a strip the room of one row of pictures. Where one picture is the page nothing moves
        // away from it, so it may reach down to the controls. What does not fit of its words is reached by scrolling.
        val free = high - line - below
        val notice = (if (fills) minOf(free - 8.dp, maxOf(high * 0.4f, WHOLE_NOTICE.dp)) else minOf(high * 0.4f, free - LEAST_ROW.dp)).coerceAtLeast(least ?: 0.dp)

        // The arrow keys go to what holds the keyboard, and from there up: they turn the pages from any control of the stage.
        // With pages the stage takes it, unless a panel is open and may be typed in.
        val held = remember { FocusRequester() }
        val takes = s.pages > 1 && view.panel == CallPanel.NONE
        LaunchedEffect(takes) { if (takes) runCatching { held.requestFocus() } }
        val keys = Modifier.onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown || s.pages < 2) return@onKeyEvent false
            when (e.key) {
                Key.DirectionRight -> { page = pageAfterArrow(s.page, s.pages, right = true, rtl = rtl); true }
                Key.DirectionLeft -> { page = pageAfterArrow(s.page, s.pages, right = false, rtl = rtl); true }
                Key.PageDown -> { turn(1); true }
                Key.PageUp -> { turn(-1); true }
                else -> false
            }
        }
        Box(Modifier.fillMaxSize().then(keys)) {
            Box(Modifier.fillMaxSize().focusRequester(held).focusable(s.pages > 1).testable("card_call_tiles", view.others.size.toString())) {
                if (fills) {
                    val main = s.main
                    // In a voice call there is nothing of oneself to see.
                    val beside = s.selfInCorner && (view.self.picture != null || view.cameraOff != null)
                    val own = if (beside) shapeOf(StageItem.Self(view.self.id)) ?: if (lies) 16f / 9f else 0.72f else null
                    val at = pair(main?.let(shapeOf), own, StagePage(wide.value, high.value, line.value, below.value, above.value, lies))
                    val other = at.other
                    val isPage = other.width >= wide.value - 0.5f && other.height >= high.value - 0.5f
                    // How far the top line and the controls stand on the tile.
                    val over = (above - other.y.dp).coerceAtLeast(0.dp)
                    val under = (below - (high.value - other.bottom).dp).coerceAtLeast(0.dp)
                    // Without a picture there is nothing to read over: the ground is dark, and a shade would dim the circle.
                    val pictured = when (main) {
                        is StageItem.Self -> view.self.picture != null
                        is StageItem.Person -> view.others.any { it.id == main.id && it.picture != null }
                        is StageItem.Share -> true
                        null -> false
                    }
                    val whose = if (view.others.isEmpty()) view.self.name.takeIf { view.self.picture != null }
                    else view.others.firstOrNull { it.id == main?.id }?.name?.takeIf { it != view.title }
                    if (main != null) Large {
                        Tile(
                            main, view, acts, if (isPage) Modifier.fillMaxSize() else Modifier.at(other),
                            large = true, bare = isPage, alone = true, named = !isPage && whose != null, above = over, below = under,
                        )
                    }
                    if (pictured && over > 0.dp) Shade(top = true, words = line)
                    if (pictured && under > 0.dp) Shade(top = false, words = below)
                    // What a tile says of itself stands on the shade and clear of the bars, since here the page is the tile. Whose
                    // picture it is, is said where the top line does not say it: one's own, or somebody's in a bigger room.
                    if (isPage && whose != null) PlateText(whose, Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = below + 7.dp).widthIn(max = wide * 0.55f))
                    if (isPage && main != null && main.id == view.pinned) Pinned(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = above + 7.dp))
                    at.own?.let {
                        Tile(StageItem.Self(view.self.id), view, acts, Modifier.at(it).shadow(8.dp, RoundedCornerShape(14.dp)), framed = true, small = it.width < 90f)
                    }
                } else if (seen.isNotEmpty()) {
                    Box(
                        Modifier.fillMaxSize().padding(start = EDGE.dp, end = EDGE.dp, top = above, bottom = below),
                    ) { if (s.main == null) Grid(s, view, acts, shapeOf, turn) else Focus(s, view, acts, shapeOf) }
                }
            }
            // The top line, what this device shares and the notice are one block: none stands over another, and a grid or a
            // strip begins under it. Over the one full picture it stands on the picture.
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topPx = it.height }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).onSizeChanged { headPx = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.onSizeChanged { linePx = it.height }) { TopLine(view, acts, stop) }
                if (room.notice) Notices(view, acts, notice, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
            }
            val foot = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            val arranges = !view.compact && view.others.isNotEmpty()
            Controls(
                view, acts, s, turn, place, words = room.words, pages = s.pages > 1 && room.pages, arranges = arranges && wide < beside,
                modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { bottomPx = it.height }.then(foot).onSizeChanged { footPx = it.height; acrossPx = it.width }
                    .fillMaxWidth().padding(bottom = underControls(short)),
            )
            if (arranges && wide >= beside) Arrange(view, acts, Modifier.align(Alignment.BottomStart).then(foot).padding(start = 16.dp, bottom = if (short) 6.dp else 24.dp))
        }
    }
}

/**
 * On the way into a call: the stage already, dark and with nobody on it, so the page does not change under the person.
 * Back keeps the call, as the bar; Leave takes it back, before the node has answered too (CSD-134 §2.3).
 */
@Composable
fun CallStageWaiting(title: String, back: () -> Unit, leave: () -> Unit, stop: @Composable () -> Unit = {}) {
    val view = StageView(
        title, StageStatus(tag = "state_call_connecting", localizedString("mobile.call_joining")), saved = null,
        self = StageFace("self", title), others = emptyList(),
    )
    OnStage(Modifier, Alignment.Center) {
        // As large as it is on the stage that follows.
        InitialsCircle(title, title, circleIn(minOf(maxWidth, maxHeight - (TOP + if (maxHeight < 420.dp) CONTROLS_SHORT else CONTROLS).dp)))
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) { TopLine(view, StageActs(back = back), stop) }
        RoundControl(
            GlyphName.HANG_UP, localizedString("mobile.call_leave"), "btn_call_leave", leave, danger = true,
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(bottom = 12.dp),
        )
    }
}

private const val EDGE = 14f
private const val TOP = 72f
private const val CONTROLS = 122f
private const val CONTROLS_SHORT = 92f
/** The line with the pages, and the space over the controls' own rows. */
private const val PAGES = 56f
/** The least height in which who is there can be seen: a circle, or a name on its plate. */
private const val LEAST_FACE = 64f
/** The least for a row of pictures, with the pages under it. */
private const val LEAST_ROW = 128f
/** What a notice needs for its words and its act in most languages, where a picture lies under it and not beside it. */
private const val WHOLE_NOTICE = 220f

private fun Modifier.at(place: Place): Modifier = offset(place.x.dp, place.y.dp).size(place.width.dp, place.height.dp)

/** As large as goes in this place in the picture's own shape, in the middle of it. */
private fun Modifier.shaped(shape: Float?): Modifier = if (shape == null) this else wrapContentSize().aspectRatio(shape)

private fun underControls(short: Boolean): Dp = if (short) 6.dp else 12.dp

/** The large picture is looked at with the mouse resting on it: it answers a press and the keyboard, and keeps its colours under the mouse. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Large(content: @Composable () -> Unit) = CompositionLocalProvider(LocalRippleConfiguration provides STILL, content = content)

@OptIn(ExperimentalMaterial3Api::class)
private val STILL = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0f, focusedAlpha = 0.1f, hoveredAlpha = 0f, pressedAlpha = 0.1f))

/** Dark behind [words], the height the words really take, and gone [SHADE_ENDS] further on. */
@Composable
private fun BoxScope.Shade(top: Boolean, words: Dp) = Box(
    Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter).fillMaxWidth()
        .height(words + SHADE_ENDS.dp).background(OverPicture.shade(top, words / (words + SHADE_ENDS.dp))),
)

private const val SHADE_ENDS = 56f

@Composable
private fun Pinned(modifier: Modifier = Modifier) = PlateText(localizedString("mobile.call_pinned"), modifier.testable("txt_call_pinned"), GlyphName.PIN)

/** Everyone the same size, in rows that fill the room there is. */
@Composable
private fun Grid(s: Stage, view: StageView, acts: StageActs, shapeOf: (StageItem) -> Float?, turn: (Int) -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val turnNow by rememberUpdatedState(turn)
    val swipe = if (s.pages < 2) Modifier else Modifier.pointerInput(s.pages, rtl) {
        var moved = 0f
        detectHorizontalDragGestures(
            onDragStart = { moved = 0f },
            onDragEnd = { if (moved < -80f) turnNow(if (rtl) -1 else 1) else if (moved > 80f) turnNow(if (rtl) 1 else -1) },
        ) { _, by -> moved += by }
    }
    val rows = s.tiles.chunked(s.columns.coerceAtLeast(1))
    Column(Modifier.fillMaxSize().then(swipe), verticalArrangement = Lay.spacedBy(StageRule.GAP.dp, Alignment.CenterVertically)) {
        for (row in rows) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Lay.spacedBy(StageRule.GAP.dp, Alignment.CenterHorizontally)) {
                // A row that is not full keeps the others' width, and stands in the middle.
                val missing = s.columns - row.size
                if (missing > 0) Spacer(Modifier.weight(missing / 2f))
                for (item in row) key(item.id) { Tile(item, view, acts, Modifier.weight(1f).fillMaxHeight().shaped(shapeOf(item))) }
                if (missing > 0) Spacer(Modifier.weight(missing / 2f))
            }
        }
    }
}

/** One large, the rest in a strip beside it or under it. */
@Composable
private fun Focus(s: Stage, view: StageView, acts: StageActs, shapeOf: (StageItem) -> Float?) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val along = if (s.strip == StripSide.SIDE) maxHeight.value else maxWidth.value
    val main = s.main ?: return@BoxWithConstraints
    @Composable
    fun strip(tile: Modifier, small: Boolean = false) {
        for (item in s.tiles) key(item.id) {
            val size = shapeOf(item)?.let { besideShare(it, s.strip, along, s.tiles.size) }
            Tile(item, view, acts, if (size == null) tile else Modifier.size(size.first.dp, size.second.dp), small = small)
        }
        if (s.more > 0) MoreTile(s.more, acts, tile)
    }
    if (s.strip == StripSide.SIDE) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
            Large { Tile(main, view, acts, Modifier.weight(1f).fillMaxHeight().shaped(shapeOf(main)), large = true) }
            Column(Modifier.width(StageRule.STRIP_WIDTH.dp).fillMaxHeight(), verticalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
                // Lower ones where the stage is low, so that each stands whole.
                strip(Modifier.fillMaxWidth().weight(1f, fill = false).height(StageRule.STRIP_TILE_HEIGHT.dp))
            }
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
            Large { Tile(main, view, acts, Modifier.weight(1f).fillMaxWidth().shaped(shapeOf(main)), large = true) }
            Row(Modifier.fillMaxWidth().height(StageRule.STRIP_TILE_HEIGHT.dp), horizontalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
                strip(Modifier.width(StageRule.STRIP_TILE_WIDTH.dp).fillMaxHeight(), small = true)
            }
        }
    }
}

@Composable
private fun MoreTile(count: Int, acts: StageActs, modifier: Modifier) {
    val says = localizedString("mobile.people_title")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.clip(TILE).background(OverPicture.tile)
            .testableClickable("btn_call_people_rest", count.toString()) { acts.panel(CallPanel.PEOPLE) }
            .semantics { role = Role.Button; contentDescription = "+$count $says" },
    ) { Text("\u200e+$count", color = OverPicture.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}

private val TILE = RoundedCornerShape(12.dp)

@Composable
private fun Tile(
    item: StageItem,
    view: StageView,
    acts: StageActs,
    modifier: Modifier,
    large: Boolean = false,
    /** The page itself: no corners, and its name is not on it. */
    bare: Boolean = false,
    framed: Boolean = false,
    /** Too narrow for words of the usual size. */
    small: Boolean = false,
    /** The large picture of a call of two: no frame while they speak, and a name only where the top line has another. */
    alone: Boolean = false,
    named: Boolean = !bare,
    /** What stands on the tile at its top and at its foot: the circle keeps clear of it. */
    above: Dp = 0.dp,
    below: Dp = 0.dp,
) {
    val share = (item as? StageItem.Share)?.let { sh -> view.shares.firstOrNull { it.id == sh.id } }
    val face = when (item) {
        is StageItem.Self -> view.self
        is StageItem.Person -> view.others.firstOrNull { it.id == item.id }
        is StageItem.Share -> null
    }
    val mine = item is StageItem.Self
    val picked = view.pinned == item.id
    var m = modifier
    if (!bare) m = m.clip(TILE)
    m = m.background(OverPicture.tile)
    if (!alone && face?.speaking == true) m = m.border(3.dp, OverPicture.speaking, TILE)
    else if (framed) m = m.border(1.5.dp, OverPicture.ink.copy(alpha = 0.35f), TILE)
    if (face != null && !mine) {
        val member = item.id
        m = if (picked) m.testableClickable("btn_call_unpin", "on") { acts.pin(null) }
        else m.testableClickable("btn_call_pin.$member") { acts.pin(member) }
        // Who speaks is read out for the person in the large place only: for everyone it would never be quiet.
        val talks = if (large && face.speaking) localizedString("mobile.call_tile_audio") else null
        m = m.semantics { selected = picked; if (talks != null) stateDescription = talks }
    }
    if (share != null && !large) {
        val stream = share.id
        m = m.testableClickable("btn_call_show_share.$stream") { acts.pin(stream) }.semantics { role = Role.Button }
    }
    val edge = if (small) 4.dp else 7.dp
    Box(m, contentAlignment = Alignment.Center) {
        if (share != null) {
            SharedPicture(share, large, small)
        } else if (face != null) {
            val picture = face.picture
            val stream = face.stream ?: face.id
            if (picture != null) {
                // Cropped to the tile, never stretched; what is cut is taken from the bottom first, so heads stay.
                Image(
                    painter = picture,
                    contentDescription = face.name,
                    contentScale = ContentScale.Crop,
                    alignment = BiasAlignment(0f, -0.35f),
                    modifier = Modifier.fillMaxSize().testable(if (mine) "media_call_self" else "media_call_video_$stream", face.id),
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight - above - below)
                    val circle = circleIn(side)
                    if (bare) {
                        // In the middle of the page, as on the way into the call, and on a low one in the middle of what is left of it.
                        val half = maxHeight / 2
                        val clear = half - circle / 2 >= above && half + circle / 2 <= maxHeight - below
                        val at = Modifier.offset(y = if (clear) 0.dp else (above - below) / 2)
                        // Alone the circle is still the room's, as before the call: nobody is there yet, and one knows who oneself is.
                        if (side >= LEAST_CIRCLE.dp) { if (mine) InitialsCircle(view.title, view.title, circle, at) else InitialsCircle(face.circle, face.letters, circle, at) }
                    }
                    else {
                        // The name takes the tile's foot and what is said of the person its head. The circle stands in the
                        // middle where it is clear of both, else between them, and there is none where that is too low.
                        val foot = below + if (named) plateHeight(small) + edge else 0.dp
                        val head = above + if (face.says != null) plateHeight(small, lines = 2) + edge else if (picked) plateHeight(small = false) + edge else 0.dp
                        val clear = (maxHeight - circle) / 2 >= maxOf(foot, head)
                        val fits = if (clear) circle else minOf(circle, maxHeight - foot - head - 4.dp)
                        if (fits >= LEAST_CIRCLE.dp) InitialsCircle(face.circle, face.letters, fits, if (clear) Modifier else Modifier.offset(y = (head - foot) / 2))
                    }
                }
            }
            if (named) PlateText(face.name, Modifier.align(Alignment.BottomStart).padding(edge).padding(bottom = below), small = small)
            val member = face.id
            if (!mine) Box(Modifier.testable("row_call_tile.$member", face.value))
            Column(Modifier.align(Alignment.TopStart).padding(edge).padding(top = if (bare) 0.dp else above), verticalArrangement = Lay.spacedBy(5.dp)) {
                if (picked && !bare) Pinned()
                face.says?.let { PlateText(it, Modifier.testable("txt_call_tile_reconnecting.$member", "link_closed"), maxLines = 2, small = small) }
            }
        }
    }
}

private const val LEAST_CIRCLE = 30f

/** The circle of whoever has no picture, by the shorter side of the room it stands in. */
private fun circleIn(side: Dp): Dp = (side * 0.42f).coerceIn(LEAST_CIRCLE.dp, 132.dp)

/** The name the circle's two letters are of; null for someone nobody here can name. */
internal val StageFace.letters: String? get() = name.takeIf { !unnamed }

/** What the circle's colour is picked by: the name, so that a person has one colour on the ring, before the call and in it. */
internal val StageFace.circle: String get() = if (unnamed) id else name

/** A shared screen: whole, never cropped, and closer by a pinch or, where there is no touch, by the wheel; then moved by a drag. */
@Composable
private fun BoxScope.SharedPicture(share: StageShare, large: Boolean, small: Boolean) {
    val says = localizedString("mobile.call_someones_screen", "who", share.owner)
    var zoom by remember(share.id) { mutableFloatStateOf(1f) }
    var at by remember(share.id) { mutableStateOf(Offset.Zero) }
    fun closer(by: Float, pan: Offset, size: IntSize) {
        zoom = (zoom * by).coerceIn(1f, 5f)
        val room = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
        at = if (zoom <= 1f) Offset.Zero else Offset((at.x + pan.x).coerceIn(-room.x, room.x), (at.y + pan.y).coerceIn(-room.y, room.y))
    }
    val touch = if (!large) Modifier else Modifier.pointerInput(share.id) {
        detectTransformGestures { _, pan, by, _ -> closer(by, pan, size) }
    }.pointerInput(share.id) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                val turned = e.changes.sumOf { it.scrollDelta.y.toDouble() }
                if (e.type != PointerEventType.Scroll || turned == 0.0) continue
                closer(if (turned < 0) 1.2f else 1 / 1.2f, Offset.Zero, size)
                e.changes.forEach { it.consume() }
            }
        }
    }
    // As a tile it is seen before its first picture is there, too.
    Box(Modifier.fillMaxSize().clipToBounds().background(if (large) OverPicture.stage else OverPicture.tile).then(touch), contentAlignment = Alignment.Center) {
        val stream = share.id
        share.picture?.let { picture ->
            Image(
                painter = picture,
                contentDescription = says,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y }
                    .testable("media_call_video_$stream", share.owner),
            )
        } ?: BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // No picture of it yet, or none any more: whose it is, as for a camera that is off.
            val fits = minOf(circleIn(minOf(maxWidth, maxHeight)), maxHeight - (plateHeight(small) + 8.dp) * 2)
            if (fits >= LEAST_CIRCLE.dp) InitialsCircle(if (share.unnamed) share.id else share.owner, share.owner.takeIf { !share.unnamed }, fits)
        }
    }
    PlateText(says, Modifier.align(Alignment.BottomStart).padding(if (small) 4.dp else 7.dp), small = small)
}

/** Back, the name, one line under it; "Not saved"; and what this device shares. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopLine(view: StageView, acts: StageActs, stop: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Lay.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Lay.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val back = localizedString("common_back")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp).clip(CircleShape).testableClickable("btn_call_back_in_call") { acts.back() }
                    .semantics { role = Role.Button; contentDescription = back },
            ) {
                Glyph(
                    GlyphName.ARROW_FORWARD, tint = OverPicture.ink, size = 22.dp,
                    modifier = Modifier.graphicsLayer { scaleX = -1f },
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    view.title, color = OverPicture.ink, style = CirisTheme.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                val under = CirisTheme.type.body.copy(fontSize = 13.sp, lineHeight = 17.sp)
                BesideOrUnder(gap = 6.dp) {
                    Text(view.status.text, color = OverPicture.ink, style = under, modifier = Modifier.testable(view.status.tag, view.status.value))
                    if (view.compact && view.saved != null) {
                        Text("·", color = OverPicture.ink, style = under)
                        Text(view.saved, color = OverPicture.ink, style = under, modifier = Modifier.testable("txt_call_save_state", "not_saved"))
                    }
                }
            }
            // The mark of a pretend call does not grow with the text: it is no part of what is judged.
            if (view.preview) CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) { PlateText("PREVIEW") }
            if (!view.compact && view.saved != null) PlateText(view.saved, Modifier.testable("txt_call_save_state", "not_saved"))
            // On the dark ground whatever the person's theme. Its own fill is solid, so it reads on any picture.
            CirisThemePart(Ground.INSTRUMENT, ColorTheme.SCARLET) {
                stop()
            }
        }
        view.sharing?.let { sh ->
            FlowRow(
                horizontalArrangement = Lay.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Lay.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                PlateText(sh.text, Modifier.align(Alignment.CenterVertically).testable(sh.tag, sh.value), GlyphName.SHARE_SCREEN, maxLines = 3)
                sh.act?.let { PlateButton(it.label, it.tag, it.run, note = it.note) }
            }
        }
    }
}

/**
 * Two short texts with a dot between them on one line, or under each other and without the dot, which would hang at the end
 * of a line or stand at the start of one. [content] is the first, the dot and the second, or the first alone.
 */
@Composable
private fun BesideOrUnder(gap: Dp, content: @Composable () -> Unit) = Layout(content) { parts, room ->
    val all = parts.map { it.measure(room.copy(minWidth = 0, minHeight = 0)) }
    val first = all.first()
    val dot = all.getOrNull(1)
    val second = all.getOrNull(2)
    val space = gap.roundToPx()
    if (dot == null || second == null) return@Layout layout(first.width, first.height) { first.placeRelative(0, 0) }
    val together = first.width + dot.width + second.width + 2 * space
    if (together <= room.maxWidth) layout(together, maxOf(first.height, second.height)) {
        first.placeRelative(0, 0); dot.placeRelative(first.width + space, 0); second.placeRelative(first.width + dot.width + 2 * space, 0)
    } else layout(maxOf(first.width, second.width), first.height + second.height) {
        first.placeRelative(0, 0); second.placeRelative(0, first.height)
    }
}

/** The first of the notices, with its act and how many more there are. */
@Composable
private fun Notices(view: StageView, acts: StageActs, most: Dp, modifier: Modifier) {
    val first = view.notices.firstOrNull() ?: return
    val more = view.notices.size - 1
    NoticePlate(
        first.text,
        modifier.heightIn(max = most).testable(first.tag, first.value),
        act = first.act?.let { a -> { PlateButton(a.label, a.tag, a.run, value = a.note, note = a.note) } },
        // Not while More is open: they are listed there, and there is nothing to open.
        more = if (more <= 0 || view.panel == CallPanel.MORE) null else {
            {
                PlateButton(localizedString("mobile.call_more_notices", "count", more.toString()), "btn_call_more_notices", { acts.panel(CallPanel.MORE) }, value = more.toString())
            }
        },
    )
}

/** The word under each control; null for a control this call or this page has not. */
private class ControlWords(val mute: String, val camera: String?, val share: String?, val people: String, val chat: String, val more: String, val leave: String) {
    fun all() = listOfNotNull(mute, camera, share, people, chat, more, leave)
}

/** How the controls stand on this page. */
private class ControlPlace(
    val words: ControlWords,
    val circle: Dp,
    /** How wide each is where a phone's six share one row evenly; null on a wide page. */
    val sixth: Dp?,
    /** The same where every word is whole at that width too, else null: each is as wide as its word, and the row wraps. */
    val each: Dp?,
    /** How high they get with their words. */
    val high: Dp,
)

@Composable
private fun controlPlace(view: StageView, short: Boolean, wide: Dp): ControlPlace {
    val words = ControlWords(
        mute = localizedString(if (view.muted) "mobile.call_unmute" else "mobile.call_mute"),
        camera = view.cameraOff?.let { localizedString(if (it) "mobile.call_video_start" else "mobile.call_video_stop") },
        // On a phone Share is in More, and while something is shared the top line has Stop sharing.
        share = if (view.canShare && !view.compact && view.sharing == null) localizedString("mobile.logs_share") else null,
        people = localizedString("mobile.people_title"), chat = localizedString("mobile.call_chat"),
        more = localizedString("nav.destination.more"), leave = localizedString("mobile.call_leave"),
    )
    val circle = if (short || view.compact) 48.dp else 52.dp
    val sixth = if (view.compact && wide < 480.dp) (wide - 24.dp) / 6 else null
    val each = if (sixth != null && LocalDensity.current.fontScale <= 1.3f && controlWordsFit(words.all(), sixth)) sixth else null
    return ControlPlace(words, circle, sixth, each, controlsHeight(words.all(), wide - 12.dp, circle, controlGap(view, each), between = 8.dp, each = each))
}

private fun controlGap(view: StageView, each: Dp?): Dp = if (each != null) 2.dp else if (view.compact) 8.dp else 12.dp

/** The round controls, Leave last and always in the same place, with their [words] where there is room for them; over them the [pages], and the arrangement where [arranges]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(view: StageView, acts: StageActs, s: Stage, turn: (Int) -> Unit, place: ControlPlace, words: Boolean, pages: Boolean, arranges: Boolean, modifier: Modifier) {
    val round = place.circle
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Lay.spacedBy(8.dp)) {
        if (pages || arranges) FlowRow(horizontalArrangement = Lay.spacedBy(18.dp, Alignment.CenterHorizontally)) {
            if (arranges) Arrange(view, acts)
            if (pages) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Lay.spacedBy(6.dp)) {
                PageButton("btn_call_page_back", localizedString("mobile.call_page_back"), forward = false) { turn(-1) }
                Text(
                    localizedString("mobile.call_page", mapOf("page" to (s.page + 1).toString(), "pages" to s.pages.toString())),
                    color = OverPicture.ink, fontSize = 13.sp, modifier = Modifier.testable("txt_call_pages", "${s.page + 1}/${s.pages}"),
                )
                PageButton("btn_call_page_next", localizedString("mobile.call_page_next"), forward = true) { turn(1) }
            }
        }
        val word = place.words
        val bare = !words
        val even = if (bare) place.sixth else place.each
        val each = if (even != null) Modifier.width(even) else Modifier
        FlowRow(
            horizontalArrangement = Lay.spacedBy(controlGap(view, even), Alignment.CenterHorizontally),
            verticalArrangement = Lay.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp).testable("card_call_controls"),
        ) {
            RoundControl(if (view.muted) GlyphName.MIC_OFF else GlyphName.MIC, word.mute, "btn_call_mute", acts.mute, active = view.muted, size = round, modifier = each, wordless = bare)
            if (word.camera != null) {
                val off = view.cameraOff == true
                RoundControl(if (off) GlyphName.CAMERA_OFF else GlyphName.CAMERA, word.camera, "btn_call_camera", acts.camera, active = off, size = round, modifier = each, wordless = bare)
            }
            if (word.share != null) {
                RoundControl(
                    GlyphName.SHARE_SCREEN, word.share, "btn_call_share", acts.share, active = view.panel == CallPanel.SHARE, size = round,
                    says = localizedString("mobile.call_share"), wordless = bare,
                )
            }
            fun open(p: CallPanel) = acts.panel(if (view.panel == p) CallPanel.NONE else p)
            RoundControl(GlyphName.PEOPLE, word.people, "btn_call_people", { open(CallPanel.PEOPLE) }, active = view.panel == CallPanel.PEOPLE, size = round, modifier = each, wordless = bare)
            RoundControl(
                GlyphName.CHAT, word.chat, "btn_call_chat", { open(CallPanel.CHAT) },
                value = if (view.unread > 0) "${view.unread} unread" else "", active = view.panel == CallPanel.CHAT,
                badge = view.unread, badgeSays = localizedString("mobile.call_unread", "count", view.unread.toString()), size = round, modifier = each, wordless = bare,
            )
            RoundControl(GlyphName.MORE, word.more, "btn_call_more", { open(CallPanel.MORE) }, active = view.panel == CallPanel.MORE, size = round, modifier = each, wordless = bare)
            RoundControl(GlyphName.HANG_UP, word.leave, "btn_call_leave", acts.leave, danger = true, size = round, modifier = each, wordless = bare)
        }
        // Read out once, when the number goes from none to one, and not again for each message: the words stay as they
        // were then. What it is now is the control's own.
        val came = if (view.unread > 0) remember { view.unread } else 0
        val says = if (came > 0) localizedString("mobile.call_unread", "count", came.toString()) else ""
        Spacer(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = says })
    }
}

/** Everyone, or Focus: the person's own choice, which lasts for the call. Neither is on until they choose. */
@Composable
private fun Arrange(view: StageView, acts: StageActs, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(OverPicture.control).selectableGroup().testable("opt_call_layout", view.arrangement.name.lowercase())) {
        @Composable
        fun one(a: Arrangement, tag: String, says: String) {
            val on = view.arrangement == a
            Box(
                contentAlignment = Alignment.Center,
                // As wide as it must be to be pressed, also where the word is two letters long.
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) OverPicture.ink else Color.Transparent)
                    .testableClickable(tag) { acts.arrange(a) }.semantics { role = Role.RadioButton; selected = on }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text(says, color = if (on) OverPicture.stage else OverPicture.ink, style = CirisTheme.type.body) }
        }
        one(Arrangement.EVERYONE, tag = "opt_call_layout.everyone", localizedString("mobile.call_layout_everyone"))
        one(Arrangement.FOCUS, tag = "opt_call_layout.focus", localizedString("mobile.call_layout_focus"))
    }
}

@Composable
private fun PageButton(tag: String, says: String, forward: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).clip(CircleShape).testableClickable(tag) { onClick() }.semantics { role = Role.Button; contentDescription = says },
    ) { Glyph(GlyphName.ARROW_FORWARD, tint = OverPicture.ink, size = 18.dp, modifier = Modifier.graphicsLayer { scaleX = if (forward) 1f else -1f }) }
}
