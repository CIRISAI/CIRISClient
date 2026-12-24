package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.stage.Arrangement
import ai.ciris.mobile.shared.calls.stage.Stage
import ai.ciris.mobile.shared.calls.stage.StageInput
import ai.ciris.mobile.shared.calls.stage.StageItem
import ai.ciris.mobile.shared.calls.stage.StageRule
import ai.ciris.mobile.shared.calls.stage.StripSide
import ai.ciris.mobile.shared.calls.stage.pageAfterArrow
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
    val picture: ImageBitmap? = null,
    val speaking: Boolean = false,
    /** What the tile says under the name while it is so: "Reconnecting…". Null for nothing. */
    val says: String? = null,
    /** The tag's own value: what was heard and seen of them, for the runner. */
    val value: String? = null,
    /** The stream the picture came on, for the tag of the picture. */
    val stream: String? = null,
)

/** A shared screen or window. */
data class StageShare(val id: String, val owner: String, val picture: ImageBitmap?)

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
)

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
    BoxWithConstraints(modifier.fillMaxSize().background(OverPicture.stage)) {
        val high = maxHeight
        val wide = maxWidth
        val short = high < 420.dp
        // The room the top line and the controls really take: they grow with the text and wrap, and no tile stands under them.
        val density = LocalDensity.current
        var topPx by remember { mutableStateOf(0) }
        var bottomPx by remember { mutableStateOf(0) }
        var linePx by remember { mutableStateOf(0) }
        val above = if (topPx == 0) TOP.dp else with(density) { topPx.toDp() }
        val below = if (bottomPx == 0) (if (short) CONTROLS_SHORT else CONTROLS).dp else with(density) { bottomPx.toDp() } + 6.dp
        // A notice leaves room for one row of pictures; what does not fit of its words is reached by scrolling.
        val notch = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }
        val line = notch + if (linePx == 0) TOP.dp else with(density) { linePx.toDp() }
        val notice = minOf(high * 0.4f, high - line - below - LEAST_ROW.dp).coerceAtLeast(LEAST_NOTICE.dp)
        val input = StageInput(
            others = view.others.map { it.id }, self = view.self.id, shares = view.shares.map { it.id },
            pinned = view.pinned, speaker = view.speaker, arrangement = view.arrangement,
            width = maxWidth.value - 2 * EDGE, height = (high - above - below).value.coerceAtLeast(80f), page = page,
        )
        val s = stage(input)
        LaunchedEffect(s.pages) { if (page >= s.pages) page = s.pages - 1 }
        val drawn by rememberUpdatedState(acts.drawn)
        LaunchedEffect(s.drawn.map { it.id }) { drawn(s.drawn, s.tiles.count { it is StageItem.Person }) }
        val turn: (Int) -> Unit = { page = turned(s.page, s.pages, it) }

        // The arrow keys go to what holds the keyboard. With pages the stage takes it, unless a panel is open and may be typed in.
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
        Box(Modifier.fillMaxSize().then(keys).focusRequester(held).focusable(s.pages > 1).testable("card_call_tiles", view.others.size.toString())) {
            val fills = s.main != null && s.strip == StripSide.NONE || s.selfInCorner
            if (fills) {
                // One picture: it is the page. The top line and the controls stand on it.
                val main = s.main
                if (main != null) Tile(main, view, acts, Modifier.fillMaxSize(), large = true, bare = true)
                Shade(top = true, words = line); Shade(top = false, words = below)
                // What a tile says of itself stands on the shade and clear of the bars, since here the page is the tile.
                if (view.others.isEmpty()) PlateText(view.self.name, Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = below + 7.dp))
                if (main != null && main.id == view.pinned) Pinned(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = above + 7.dp))
                // In a voice call there is nothing of oneself to see.
                if (s.selfInCorner && (view.self.picture != null || view.cameraOff != null)) {
                    val upright = high > wide
                    val w = if (upright) 104.dp else (wide * 0.19f).coerceIn(120.dp, 230.dp)
                    Tile(
                        StageItem.Self(view.self.id), view, acts,
                        Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = below + 6.dp)
                            .width(w).aspectRatio(if (upright) 0.72f else 16f / 9f).shadow(8.dp, RoundedCornerShape(14.dp)),
                        framed = true,
                    )
                }
            } else {
                Box(
                    Modifier.fillMaxSize().padding(start = EDGE.dp, end = EDGE.dp, top = above, bottom = below),
                ) { if (s.main == null) Grid(s, view, acts, turn) else Focus(s, view, acts) }
            }
        }
        // The top line, what this device shares and the notice are one block: none stands over another, and a grid or a
        // strip begins under it. Over the one full picture it stands on the picture.
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topPx = it.height }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.onSizeChanged { linePx = it.height }) { TopLine(view, acts, stop) }
            Notices(view, acts, notice, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
        }
        val foot = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
        val arranges = !view.compact && view.others.isNotEmpty()
        Controls(
            view, acts, s, turn, short, wide, arranges = arranges && wide < beside,
            modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { bottomPx = it.height }.then(foot),
        )
        if (arranges && wide >= beside) Arrange(view, acts, Modifier.align(Alignment.BottomStart).then(foot).padding(start = 16.dp, bottom = if (short) 6.dp else 24.dp))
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
    Box(Modifier.fillMaxSize().background(OverPicture.stage), contentAlignment = Alignment.Center) {
        InitialsCircle(title, title, 132.dp)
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
private const val LEAST_ROW = 128f
private const val LEAST_NOTICE = 96f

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
private fun Grid(s: Stage, view: StageView, acts: StageActs, turn: (Int) -> Unit) {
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
                for (item in row) key(item.id) { Tile(item, view, acts, Modifier.weight(1f).fillMaxHeight()) }
                if (missing > 0) Spacer(Modifier.weight(missing / 2f))
            }
        }
    }
}

/** One large, the rest in a strip beside it or under it. */
@Composable
private fun Focus(s: Stage, view: StageView, acts: StageActs) {
    val main = s.main ?: return
    @Composable
    fun strip(tile: Modifier) {
        for (item in s.tiles) key(item.id) { Tile(item, view, acts, tile) }
        if (s.more > 0) MoreTile(s.more, acts, tile)
    }
    if (s.strip == StripSide.SIDE) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
            Tile(main, view, acts, Modifier.weight(1f).fillMaxHeight(), large = true)
            Column(Modifier.width(StageRule.STRIP_WIDTH.dp).fillMaxHeight(), verticalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
                strip(Modifier.fillMaxWidth().height(StageRule.STRIP_TILE_HEIGHT.dp))
            }
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
            Tile(main, view, acts, Modifier.weight(1f).fillMaxWidth(), large = true)
            Row(Modifier.fillMaxWidth().height(StageRule.STRIP_TILE_HEIGHT.dp), horizontalArrangement = Lay.spacedBy(StageRule.GAP.dp)) {
                strip(Modifier.width(StageRule.STRIP_TILE_WIDTH.dp).fillMaxHeight())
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
    /** The page itself: no corners, no name on it, since the top line says it. */
    bare: Boolean = false,
    framed: Boolean = false,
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
    if (!bare && face?.speaking == true) m = m.border(3.dp, OverPicture.speaking, TILE)
    else if (framed) m = m.border(1.5.dp, OverPicture.ink.copy(alpha = 0.35f), TILE)
    if (face != null && !mine) {
        val member = item.id
        m = if (picked) m.testableClickable("btn_call_unpin", "on") { acts.pin(null) }
        else m.testableClickable("btn_call_pin.$member") { acts.pin(member) }
        // Who speaks is read out for the person in the large place only: for everyone it would never be quiet.
        val talks = if (large && face.speaking) localizedString("mobile.call_tile_audio") else null
        m = m.semantics { selected = picked; if (talks != null) stateDescription = talks }
    }
    Box(m, contentAlignment = Alignment.Center) {
        if (share != null) {
            SharedPicture(share, large)
        } else if (face != null) {
            val picture = face.picture
            val stream = face.stream ?: face.id
            if (picture != null) {
                // Cropped to the tile, never stretched; what is cut is taken from the bottom first, so heads stay.
                Image(
                    bitmap = picture,
                    contentDescription = face.name,
                    contentScale = ContentScale.Crop,
                    alignment = BiasAlignment(0f, -0.35f),
                    modifier = Modifier.fillMaxSize().testable(if (mine) "media_call_self" else "media_call_video_$stream", face.id),
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight)
                    // In a small tile the name takes the lower part, so the circle stands above it.
                    // What is said about the person needs that place in a small tile; the name stays.
                    if (side >= 110.dp || face.says == null) InitialsCircle(face.id, face.name, (side * 0.42f).coerceIn(30.dp, 132.dp), if (side < 110.dp) Modifier.padding(bottom = 24.dp) else Modifier)
                }
            }
            if (!bare) PlateText(face.name, Modifier.align(Alignment.BottomStart).padding(7.dp))
            val member = face.id
            if (!mine) Box(Modifier.testable("row_call_tile.$member", face.value))
            Column(Modifier.align(Alignment.TopStart).padding(7.dp), verticalArrangement = Lay.spacedBy(5.dp)) {
                if (picked && !bare) Pinned()
                face.says?.let { PlateText(it, Modifier.testable("txt_call_tile_reconnecting.$member", "link_closed"), maxLines = 2) }
            }
        }
    }
}

/** A shared screen: whole, never cropped, and closer by a pinch or, where there is no touch, by the wheel; then moved by a drag. */
@Composable
private fun BoxScope.SharedPicture(share: StageShare, large: Boolean) {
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
    Box(Modifier.fillMaxSize().clipToBounds().background(OverPicture.stage).then(touch), contentAlignment = Alignment.Center) {
        val stream = share.id
        share.picture?.let { picture ->
            Image(
                bitmap = picture,
                contentDescription = says,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y }
                    .testable("media_call_video_$stream", share.owner),
            )
        }
    }
    PlateText(says, Modifier.align(Alignment.BottomStart).padding(7.dp))
}

/** Back, the name, one line under it; "Not saved"; and what this device shares. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopLine(view: StageView, acts: StageActs, stop: @Composable () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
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
                    modifier = Modifier.graphicsLayer { scaleX = if (rtl) 1f else -1f },
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    view.title, color = OverPicture.ink, style = CirisTheme.type.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                val under = CirisTheme.type.body.copy(fontSize = 13.sp, lineHeight = 17.sp)
                FlowRow(horizontalArrangement = Lay.spacedBy(6.dp)) {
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

/** The round controls, Leave last and always in the same place; over them the pages, and the arrangement where [arranges]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(view: StageView, acts: StageActs, s: Stage, turn: (Int) -> Unit, short: Boolean, wide: Dp, arranges: Boolean, modifier: Modifier) {
    val round: Dp = if (short || view.compact) 48.dp else 52.dp
    Column(modifier.fillMaxWidth().padding(bottom = if (short) 6.dp else 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Lay.spacedBy(8.dp)) {
        if (s.pages > 1 || arranges) FlowRow(horizontalArrangement = Lay.spacedBy(18.dp, Alignment.CenterHorizontally)) {
            if (arranges) Arrange(view, acts)
            if (s.pages > 1) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Lay.spacedBy(6.dp)) {
                PageButton("btn_call_page_back", localizedString("mobile.call_page_back"), forward = false) { turn(-1) }
                Text(
                    localizedString("mobile.call_page", mapOf("page" to (s.page + 1).toString(), "pages" to s.pages.toString())),
                    color = OverPicture.ink, fontSize = 13.sp, modifier = Modifier.testable("txt_call_pages", "${s.page + 1}/${s.pages}"),
                )
                PageButton("btn_call_page_next", localizedString("mobile.call_page_next"), forward = true) { turn(1) }
            }
        }
        FlowRow(
            horizontalArrangement = Lay.spacedBy(if (view.compact) 2.dp else 12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Lay.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp).testable("card_call_controls"),
        ) {
            val mute = localizedString(if (view.muted) "mobile.call_unmute" else "mobile.call_mute")
            val camera = view.cameraOff?.let { localizedString(if (it) "mobile.call_video_start" else "mobile.call_video_stop") }
            // On a phone all six stand in one row, each as wide as the next, while none of their words is broken; else the row wraps.
            val sixth = (wide - 24.dp) / 6
            val words = listOfNotNull(
                mute, camera, localizedString("mobile.people_title"), localizedString("mobile.call_chat"), localizedString("nav.destination.more"), localizedString("mobile.call_leave"),
            )
            val each = if (view.compact && wide < 480.dp && LocalDensity.current.fontScale <= 1.3f && controlWordsFit(words, sixth)) Modifier.width(sixth) else Modifier
            RoundControl(if (view.muted) GlyphName.MIC_OFF else GlyphName.MIC, mute, "btn_call_mute", acts.mute, active = view.muted, size = round, modifier = each)
            if (camera != null) {
                val off = view.cameraOff == true
                RoundControl(if (off) GlyphName.CAMERA_OFF else GlyphName.CAMERA, camera, "btn_call_camera", acts.camera, active = off, size = round, modifier = each)
            }
            if (view.canShare && !view.compact && view.sharing == null) {
                RoundControl(
                    GlyphName.SHARE_SCREEN, localizedString("mobile.logs_share"), "btn_call_share", acts.share, active = view.panel == CallPanel.SHARE, size = round,
                    says = localizedString("mobile.call_share"),
                )
            }
            fun open(p: CallPanel) = acts.panel(if (view.panel == p) CallPanel.NONE else p)
            RoundControl(GlyphName.PEOPLE, localizedString("mobile.people_title"), "btn_call_people", { open(CallPanel.PEOPLE) }, active = view.panel == CallPanel.PEOPLE, size = round, modifier = each)
            RoundControl(
                GlyphName.CHAT, localizedString("mobile.call_chat"), "btn_call_chat", { open(CallPanel.CHAT) },
                value = if (view.unread > 0) "${view.unread} unread" else "", active = view.panel == CallPanel.CHAT,
                badge = view.unread, badgeSays = localizedString("mobile.call_unread", "count", view.unread.toString()), size = round, modifier = each,
            )
            RoundControl(GlyphName.MORE, localizedString("nav.destination.more"), "btn_call_more", { open(CallPanel.MORE) }, active = view.panel == CallPanel.MORE, size = round, modifier = each)
            RoundControl(GlyphName.HANG_UP, localizedString("mobile.call_leave"), "btn_call_leave", acts.leave, danger = true, size = round, modifier = each)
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
                modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) OverPicture.ink else Color.Transparent)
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
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).clip(CircleShape).testableClickable(tag) { onClick() }.semantics { role = Role.Button; contentDescription = says },
    ) { Glyph(GlyphName.ARROW_FORWARD, tint = OverPicture.ink, size = 18.dp, modifier = Modifier.graphicsLayer { scaleX = if (forward != rtl) 1f else -1f }) }
}
