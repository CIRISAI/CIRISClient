package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.ShellEntry
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.ASSISTANT_TAG
import ai.ciris.mobile.shared.destinationOf
import ai.ciris.mobile.shared.firstPage
import ai.ciris.mobile.shared.id
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.openEntry
import ai.ciris.mobile.shared.pageRows
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.screenToSurface
import ai.ciris.mobile.shared.surfaceToScreen
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.tag
import ai.ciris.mobile.shared.ui.components.CIRISSignet
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.nav.NavTags
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.wholeWords
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.LocalLayoutBand
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * THE DESTINATIONS SHELL (CSD-149 §2.1, CIRISClient#543): what every app draws, on every platform (CIRISClient#547).
 *
 * The top bar names the open destination and carries CSD-145's stop at its end, in every destination, in the same
 * place. Under it is the place of the conditions notice, empty here. The five destinations, always in the same order,
 * are a bottom bar on a compact window and a rail on a wide one (`LocalLayoutBand.rail`); nothing else differs between
 * the two but the one stated exception: on a compact window the bar gives way to a chat's composer (CIRISClient#186).
 * The rail cannot be put away (CSD-149 §6.3, 7).
 *
 * Today's screens are drawn inside it, placed by [destinationOf] (§2.7). It is the only shell: the old grid of circles
 * and tabs was deleted in phase 2 of CIRISClient#547.
 */
@Composable
internal fun DestinationsShell(
    screen: Screen,
    hasAgent: Boolean,
    /** The screen is a chat whose composer owns the bottom edge: on a compact window the bar yields to it. */
    hostsComposer: Boolean,
    onBack: (() -> Unit)?,
    onDestination: (ShellDestination) -> Unit,
    /** Null for a session that can't stop the AI assistant ([stopOffered]): the control is then not there. */
    onStop: (() -> Unit)?,
    /** A row the frame draws itself (§2.11, a card on the page an entry opens on) opens its screen. */
    onOpen: (Screen) -> Unit,
    /**
     * The opened thing's own name, where the screen alone does not say which thing is open: a group's page is one
     * screen for every group, and the top bar reads that group's name (CSD-103 §1). Null is the card's name.
     */
    openedName: String? = null,
    /** The other device the app is connected to, by its name; null on this one and in a browser (§2.1, 3). A press opens Server Connection. */
    device: String? = null,
    onDevice: () -> Unit = {},
    /** The notice under the top bar (CSD-146): drawn by the caller, absent when nothing holds. */
    notice: @Composable () -> Unit = {},
    /** How many things wait for the person's answer in a destination (§2.5): drawn on its sign in the bar and beside its name in the rail. */
    counts: Map<ShellDestination, Int> = emptyMap(),
    /** The line that says what waits ([WaitingLine]), under the notice; not over a call's stage. */
    waiting: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val hands = remember { Hands() }
    CompositionLocalProvider(LocalHands provides hands) {
        ShellFrame(screen, hasAgent, hostsComposer, onBack, onDestination, onStop, onOpen, openedName, device, onDevice, notice, counts, waiting, content)
    }
}

@Composable
private fun ShellFrame(
    screen: Screen, hasAgent: Boolean, hostsComposer: Boolean, onBack: (() -> Unit)?, onDestination: (ShellDestination) -> Unit, onStop: (() -> Unit)?,
    onOpen: (Screen) -> Unit, openedName: String?, device: String?, onDevice: () -> Unit, notice: @Composable () -> Unit,
    counts: Map<ShellDestination, Int>, waiting: @Composable () -> Unit, content: @Composable () -> Unit,
) {
    val watched = Modifier.watching(LocalHands.current)
    val band = LocalLayoutBand.current
    val t = CirisTheme.tokens
    val open = destinationOf(screen)
    // The AI assistant's own item (§2.2): drawn where one is attached, and the item marked while its conversation is
    // open, which §2.7 still places in Chats (so `/state` reads `chats` there, and Chats is not marked).
    val assistant = AssistantItem(
        drawn = hasAgent,
        on = hasAgent && screen == Screen.Interact,
        onOpen = { onOpen(Screen.Interact) },
    )
    val publishedTitle = rememberShellCardTitleSlot()
    val stage = remember { mutableStateOf(false) }
    // An open chat on a phone: its name and controls in the shell's own line, and no second or third one.
    val oneLine = remember { mutableStateOf<ShellOneLine?>(null) }
    val stop: @Composable () -> Unit = { StopEverything(onStop, compact = !band.rail) }
    val body: @Composable ColumnScope.() -> Unit = {
        // ONE TITLE (CSD-149 §2.1, 1): the top bar names the opened thing, and the header under it keeps the back
        // arrow. A screen that publishes its own title (a chat's name) keeps it in the header, under the destination.
        val opened = (openedName?.takeIf { it.isNotBlank() } ?: cardTitle(screen, open)).takeIf { publishedTitle.value == null }
        // A page that fills the screen with a picture (a call's stage, CSD-134 §2.8) draws the back, the name and the
        // stop on it, in their places; the bar would stand over the picture with a second name.
        val chat = oneLine.value?.takeIf { !band.rail && !stage.value }
        if (chat != null) OneLineBar(chat, onBack, onStop)
        else if (!stage.value) TopBar(open, opened, onStop, compact = !band.rail)
        // Whose everything is that stands below. A line of its own, so an open chat's one line keeps its name, its Call and the stop.
        if (device != null && !stage.value) DeviceInUse(device, onDevice)
        // THE CONDITIONS NOTICE'S PLACE (CSD-149 §2.1, 2): shown under the top bar when it has something to say, and
        // absent otherwise. Its content is the shell `notice` CIRISConstitution ruled on 2026-12-19
        // (CIRISConstitution#251, registry draft 7), drawn by CSD-146 (NoticePlace.kt).
        notice()
        if (!stage.value) waiting()
        if (!stage.value && chat == null) CardHeader(null, onBack, publishedTitle.value)
        // The other cards of the entry that opened this page are rows ON the page, its last (CSD-149 §2.11): the page
        // draws them where its own content ends, so nothing sits above what waits for the person's answer.
        val rows = pageRows(screen, hasAgent)
        val pageRowsSlot: (@Composable () -> Unit)? = if (rows.isEmpty()) null else ({ PageRows(rows, onOpen) })
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(
                LocalShellCardTitle provides publishedTitle, LocalShellPageRows provides pageRowsSlot, LocalShellStage provides ShellStage(stage, stop),
                LocalShellOneLine provides oneLine.takeIf { !band.rail },
            ) { content() }
        }
    }
    if (band.rail) {
        Row(modifier = watched.fillMaxSize().background(t.ground)) {
            Rail(open, onDestination, assistant, counts)
            VerticalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) { body() }
        }
    } else {
        Column(modifier = watched.fillMaxSize().background(t.ground)) {
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) { body() }
            if (!hostsComposer && !stage.value) BottomBar(open, onDestination, assistant, counts)
        }
    }
}

/** The destination's label key: the old grid's tab names where they say the same (`nav.tab.*`), and Me and More (CSD-149 §2.2). */
internal fun destinationLabelKey(d: ShellDestination): String = when (d) {
    ShellDestination.CHATS -> "nav.tab.chats"
    ShellDestination.PEOPLE -> "nav.tab.people"
    ShellDestination.FILES -> "nav.tab.files"
    ShellDestination.ME -> "nav.destination.me"
    ShellDestination.MORE -> "nav.destination.more"
}

private fun destinationGlyph(d: ShellDestination): GlyphName = when (d) {
    ShellDestination.CHATS -> GlyphName.CHAT
    ShellDestination.PEOPLE -> GlyphName.PERSON
    ShellDestination.FILES -> GlyphName.FILE
    ShellDestination.ME -> GlyphName.IDENTITY
    ShellDestination.MORE -> GlyphName.SETTINGS
}

/**
 * The opened thing's name, which the top bar says: an entry's name on its list, the card's name on a card, and
 * nothing on a destination's first page, where the top bar names the destination.
 */
@Composable
private fun cardTitle(screen: Screen, open: ShellDestination?): String? {
    if (open != null && screen == firstPage(open)) return null
    // The assistant's conversation is named as its row on Chats names it (CSD-110), as a chat is named for its person.
    if (screen == Screen.Interact) return localizedString("mobile.chat_your_agent")
    val entry = when (screen) {
        is Screen.MePage -> ShellEntry.byId(ShellDestination.ME, screen.entry)
        is Screen.MorePage -> ShellEntry.byId(ShellDestination.MORE, screen.row)
        else -> null
    }
    if (entry != null) return localizedString(entry.labelKey)
    return screenToSurface(screen)?.let { surfaceLabel(it) }
}

@Composable
private fun TopBar(open: ShellDestination?, opened: String?, onStop: (() -> Unit)?, compact: Boolean) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(t.ground)
            .statusBarsPadding()
            // The stop is taller than it looks, so the bar is as high as before.
            .padding(start = 12.dp, end = if (compact) 5.dp else 12.dp, top = if (compact) 0.dp else 3.dp, bottom = if (compact) 0.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // However many lines the name has, the stop stands where it stands beside one.
        val line = with(LocalDensity.current) { type.title.lineHeight.roundToPx() }
        val besideTheStop = Modifier.weight(1f).alignBy { line / 2 }
        if (opened != null) {
            // The opened thing's name keeps the tag it had in the header: it is drawn once, here.
            ShellCardTitle(opened, besideTheStop)
        } else {
            Text(
                open?.let { localizedString(destinationLabelKey(it)) } ?: "CIRIS",
                style = type.title, color = t.ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = besideTheStop.wholeWords(),
            )
        }
        // The stop (CSD-145): always on screen, above the scroll, in the same place in every destination.
        StopEverything(onStop, compact, Modifier.alignBy { it.measuredHeight / 2 })
    }
}

/** An open chat's one line on a phone: back, the name with the line under it, the chat's controls, and the stop where it always is. */
@Composable
private fun OneLineBar(chat: ShellOneLine, onBack: (() -> Unit)?, onStop: (() -> Unit)?) {
    val t = CirisTheme.tokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(t.ground)
            .statusBarsPadding()
            .padding(start = 2.dp, end = 5.dp)
            .shellCardHeader(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) BackArrow(onBack, size = 44.dp) else androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
        PublishedName(chat.title, Modifier.weight(1f))
        CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides t.ink) { BarControls(actions = chat.actions) }
        StopEverything(onStop, compact = true)
    }
}

/** What a page that fills the screen with a picture is given: say so with [up], and draw [stop] at the end of its own top line. */
internal class ShellStage(val up: androidx.compose.runtime.MutableState<Boolean>, val stop: @Composable () -> Unit)

internal val LocalShellStage = androidx.compose.runtime.staticCompositionLocalOf<ShellStage?> { null }

/** CSD-145's stop, the same control wherever the top line is drawn: at its end, in the person's own ground or on the dark one. Nothing for a session that can't stop the AI assistant. */
@Composable
internal fun StopEverything(onStop: (() -> Unit)?, compact: Boolean, modifier: Modifier = Modifier) {
    if (onStop == null) return
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    // The place to press is larger than what is drawn: 48 dp on a phone, 40 dp where there is a pointer.
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.sizeIn(minWidth = if (compact) 48.dp else 40.dp, minHeight = if (compact) 48.dp else 40.dp).clip(CirisShape.chip)
            .testableClickable(NavTags.STOP_TAG, localizedString("nav.stop_everything")) { onStop() },
    ) {
        Row(
            modifier = Modifier
                .clip(CirisShape.chip)
                .background(t.danger.copy(alpha = 0.10f).compositeOver(t.ground))
                .border(CirisShape.hairlineWidth, t.danger.copy(alpha = 0.45f).compositeOver(t.ground), CirisShape.chip)
                .padding(horizontal = if (compact) 9.dp else 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Glyph(GlyphName.STOP, tint = t.danger, size = 16.dp, contentDescription = localizedString("nav.stop_everything"))
            if (!compact) Text(localizedString("nav.stop_everything"), style = type.label, color = t.danger)
        }
    }
}

/**
 * The rows a page draws as its last (CSD-149 §2.11, "An entry that opens on one card's page"): the entry's other
 * cards. Null on a page no entry opens on. The page that an entry opens on calls it where its
 * own content ends; the frame draws nothing above the page.
 */
internal val LocalShellPageRows = androidx.compose.runtime.staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** §2.11's "An entry that opens on one card's page": the entry's other cards, as rows of that page. */
@Composable
private fun PageRows(rows: List<NavSurface>, onOpen: (Screen) -> Unit) {
    val t = CirisTheme.tokens
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (s in rows) {
            ItemRow(
                glyph = GlyphName.CIRCLE,
                glyphTint = t.dim,
                title = surfaceLabel(s),
                tag = NavTags.navTag(s),
                onClick = { onOpen(surfaceToScreen(s)) },
            )
        }
    }
}

@Composable
private fun BottomBar(open: ShellDestination?, onDestination: (ShellDestination) -> Unit, assistant: AssistantItem, counts: Map<ShellDestination, Int>) {
    val entries = buildList {
        for (d in ShellDestination.entries) {
            add(BarEntry(destinationGlyph(d), localizedString(destinationLabelKey(d)), d.tag, on = d == open && !assistant.on, count = counts[d] ?: 0) { onDestination(d) })
        }
        if (assistant.drawn) add(BarEntry(GlyphName.AGENT, localizedString(ASSISTANT_LABEL_KEY), ASSISTANT_TAG, on = assistant.on, onClick = assistant.onOpen))
    }
    val t = CirisTheme.tokens
    Column(modifier = Modifier.fillMaxWidth().background(t.raised)) {
        HorizontalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
        BarRow(entries, Modifier.navigationBarsPadding())
    }
}

/**
 * One entry of the bottom bar: its glyph, its words (always its accessible name), its tag, whether it is open, and how many things wait
 * behind it. The count lies on the glyph and is no part of the label: the bar measures its labels, and a count must not change that.
 */
internal class BarEntry(val glyph: GlyphName, val label: String, val tag: String, val on: Boolean, val count: Int = 0, val onClick: () -> Unit)

/** "3"; from a hundred on "99+", which still fits. */
internal fun countWords(n: Int): String = if (n > 99) "99+" else n.toString()

/** How many wait, on [of]'s sign. A set size: at large text the number is in the entry's accessible name, and in the line on the page. */
@Composable
private fun CountMark(n: Int, of: String, modifier: Modifier = Modifier) {
    val t = CirisTheme.tokens
    val words = countWords(n)
    val size = with(LocalDensity.current) { 10.dp.toSp() }
    Box(
        modifier.defaultMinSize(minWidth = 16.dp, minHeight = 16.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).background(t.brand)
            .testable(WaitingTags.count(of), words).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.text.BasicText(
            words, style = CirisTheme.type.label.copy(fontSize = size, lineHeight = size * 1.2f, letterSpacing = 0.sp, color = t.onAccent), maxLines = 1, softWrap = false,
        )
    }
}

/** The size bar labels start from (the theme's label size) and the least they may be drawn at: readable, never smaller. */
internal val BAR_LABEL_FLOOR_SP = 10f
private const val BAR_LABEL_STEP_SP = 0.5f
private const val BAR_SLACK_PX = 4
private val BAR_ITEM_PAD = 4.dp
/** The narrowest an entry drawn as its glyph alone is given, beside a selected entry that needs room for its label. */
private val BAR_ICON_ONLY_MIN = 44.dp

/** How the bar draws its labels ([barLayout]). */
internal sealed class BarLayout {
    /** Every label under its entry, all at [sizeSp], the entries of equal width. */
    data class All(val sizeSp: Float) : BarLayout()
    /** Only the open entry's label, at [sizeSp]; that entry is [selectedWidthPx] wide and the others share the rest. */
    data class Selected(val sizeSp: Float, val selectedWidthPx: Int) : BarLayout()
    /** Only the open entry's label, on a line of its own under the glyphs, the bar's whole width (a word no entry can hold). */
    data class SelectedOwnLine(val sizeSp: Float) : BarLayout()
}

/**
 * Tests only: what the bar decided ([layout]) and, for each entry, whether its label was drawn and whether the text the
 * screen laid out is whole ([barLabelFits] on the real layout). Null in the app.
 */
internal object BarLabelProbe {
    var onLayout: ((BarLayout) -> Unit)? = null
    var onLaid: ((tag: String, label: String, fits: Boolean) -> Unit)? = null
}

/**
 * Whether a label is drawn whole: nothing cut off ([TextLayoutResult.hasVisualOverflow]: a third line, or an ellipsis),
 * and no word broken between two lines. A line may end after a space or a hyphen; in a script written without spaces
 * (Thai, Burmese, Chinese, Japanese) any break is one the script allows.
 */
internal fun barLabelFits(layout: androidx.compose.ui.text.TextLayoutResult, text: String): Boolean {
    if (layout.hasVisualOverflow) return false
    for (i in 0 until layout.lineCount - 1) {
        val end = layout.getLineEnd(i)
        if (end <= 0 || end >= text.length) continue
        val a = text[end - 1]
        val b = text[end]
        if (a.isWhitespace() || b.isWhitespace() || a == '-' || a == '\u2010') continue
        if (unspacedScript(a) || unspacedScript(b)) continue
        return false
    }
    return true
}

private fun unspacedScript(c: Char): Boolean = c.code in 0x0E00..0x0EFF || c.code in 0x1000..0x109F ||
    c.code in 0x1780..0x17FF || c.code in 0x3000..0x9FFF || c.code in 0xF900..0xFAFF || c.code in 0xFF00..0xFFEF

private fun barStyle(base: androidx.compose.ui.text.TextStyle, sizeSp: Float) =
    base.copy(fontSize = sizeSp.sp, lineHeight = (sizeSp + 2f).sp, letterSpacing = 0.sp, textAlign = TextAlign.Center)

private fun fitsAt(
    measurer: androidx.compose.ui.text.TextMeasurer, base: androidx.compose.ui.text.TextStyle,
    label: String, widthPx: Int, sizeSp: Float,
): Boolean {
    if (widthPx <= 0) return false
    val r = measurer.measure(
        androidx.compose.ui.text.AnnotatedString(label), barStyle(base, sizeSp), overflow = TextOverflow.Clip,
        softWrap = true, maxLines = 2, constraints = androidx.compose.ui.unit.Constraints(maxWidth = widthPx),
    )
    return barLabelFits(r, label)
}

/**
 * THE BAR MEASURES ITS LABELS (the client lead's ruling, 0.7.0; CIRISAgent run 50953197024 drew "AI assi…" at 320 dp and
 * "AI assist…" on an iPhone 17 Pro, and a fixed rule held on one machine's fonts and not on Linux CI's). With the real font
 * and each entry's real width: every label is drawn, all at one size, the largest from the theme's label size down to
 * [BAR_LABEL_FLOOR_SP] at which every one fits whole in two lines. When they do not all fit, only the open entry's label is
 * drawn: that entry is given the width its label needs (the others keep their glyphs and share the rest), and a label one
 * word of which is wider than any entry can be takes a line of its own under the glyphs. Never an ellipsis, never a word
 * broken, never smaller than [BAR_LABEL_FLOOR_SP].
 */
internal fun barLayout(
    measurer: androidx.compose.ui.text.TextMeasurer, base: androidx.compose.ui.text.TextStyle,
    labels: List<String>, selected: Int?, rowWidthPx: Int, padPx: Int, iconOnlyMinPx: Int,
): BarLayout {
    val start = maxOf(BAR_LABEL_FLOOR_SP, if (base.fontSize.isSp) base.fontSize.value else BAR_LABEL_FLOOR_SP)
    val sizes = generateSequence(start) { it - BAR_LABEL_STEP_SP }.takeWhile { it >= BAR_LABEL_FLOOR_SP - 0.001f }.toList()
    val n = labels.size.coerceAtLeast(1)
    // Measured a few pixels narrower than the entry is: the row hands out its pixels by weight and rounds, so an entry may
    // be a pixel or two narrower than its share, and a label measured to the pixel would then lose its last letters.
    val equal = rowWidthPx / n - padPx - BAR_SLACK_PX
    sizes.firstOrNull { size -> labels.all { fitsAt(measurer, base, it, equal, size) } }?.let { return BarLayout.All(it) }
    if (selected == null) return BarLayout.Selected(start, rowWidthPx / n)
    val label = labels[selected]
    val widest = rowWidthPx - (n - 1) * iconOnlyMinPx
    for (size in sizes) {
        if (!fitsAt(measurer, base, label, widest - padPx - BAR_SLACK_PX, size)) continue
        // The least width that holds it, found by halving between an equal share and the widest it can be given.
        var lo = rowWidthPx / n
        var hi = widest
        while (hi - lo > 2) {
            val mid = (lo + hi) / 2
            if (fitsAt(measurer, base, label, mid - padPx - BAR_SLACK_PX, size)) hi = mid else lo = mid
        }
        return BarLayout.Selected(size, minOf(widest, maxOf(hi + BAR_SLACK_PX, rowWidthPx / n)))
    }
    return BarLayout.SelectedOwnLine(BAR_LABEL_FLOOR_SP)
}

/** The bar's entries in a row the bar's width, their labels as [barLayout] decides. */
@Composable
internal fun BarRow(entries: List<BarEntry>, modifier: Modifier = Modifier) {
    val base = CirisTheme.type.label
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val rowPx = constraints.maxWidth
        val padPx = with(density) { (BAR_ITEM_PAD * 2).roundToPx() }
        val minPx = with(density) { BAR_ICON_ONLY_MIN.roundToPx() }
        val labels = entries.map { it.label }
        val selected = entries.indexOfFirst { it.on }.takeIf { it >= 0 }
        val layout = remember(labels, selected, rowPx, base) { barLayout(measurer, base, labels, selected, rowPx, padPx, minPx) }
        BarLabelProbe.onLayout?.invoke(layout)
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                entries.forEachIndexed { i, e ->
                    val (weight, labelSp) = when (layout) {
                        is BarLayout.All -> 1f to layout.sizeSp
                        is BarLayout.Selected ->
                            if (i == selected) {
                                val rest = (rowPx - layout.selectedWidthPx).coerceAtLeast(1).toFloat() / (entries.size - 1).coerceAtLeast(1)
                                (layout.selectedWidthPx / rest) to layout.sizeSp
                            } else 1f to null
                        is BarLayout.SelectedOwnLine -> 1f to null
                    }
                    BarItem(e, labelSp, Modifier.weight(weight))
                }
            }
            if (layout is BarLayout.SelectedOwnLine && selected != null) {
                val e = entries[selected]
                BarText(e, layout.sizeSp, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun BarText(e: BarEntry, sizeSp: Float, modifier: Modifier = Modifier) {
    val t = CirisTheme.tokens
    // The same callback as long as the label is the same, and none at all in the app. Compose throws a text's measured layout
    // away whenever it is handed another callback, and [e] is made anew at every change of page: so each change emptied every
    // label's layout, and once one was drawn before it was measured again ("You must call layoutWithConstraints first": the app
    // ended on an iPhone, 2026-12-25).
    val probe = BarLabelProbe.onLaid
    val laid: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = remember(probe, e.tag, e.label) {
        if (probe == null) null else { r -> probe(e.tag, e.label, barLabelFits(r, e.label)) }
    }
    // BasicText, not Text: drawn with exactly the style the bar measured ([barLayout]), nothing merged in from around it.
    androidx.compose.foundation.text.BasicText(
        e.label,
        style = barStyle(CirisTheme.type.label, sizeSp).copy(color = if (e.on) t.brand else t.ink),
        maxLines = 2, overflow = TextOverflow.Clip, softWrap = true,
        modifier = modifier,
        onTextLayout = laid,
    )
}

/** One entry: its glyph, and its label when [labelSp] says it is drawn. Its name and tag are the same either way. */
@Composable
private fun BarItem(e: BarEntry, labelSp: Float?, modifier: Modifier) {
    val t = CirisTheme.tokens
    Column(
        modifier = modifier
            .clip(CirisShape.card)
            .testableClickable(e.tag, e.label) { e.onClick() }
            .semantics(mergeDescendants = true) { contentDescription = if (e.count > 0) "${e.label}, ${countWords(e.count)}" else e.label }
            .padding(vertical = 4.dp, horizontal = BAR_ITEM_PAD),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val dimmed = Modifier.alpha(if (e.on) 1f else 0.55f)
        Box {
            Box(dimmed) { Glyph(e.glyph, tint = if (e.on) t.brand else t.ink, size = 21.dp) }
            // On the sign's corner, over its edge: it takes no room, so nothing in the bar moves when it comes or goes.
            if (e.count > 0) CountMark(e.count, e.tag, Modifier.align(Alignment.TopEnd).wrapContentSize(unbounded = true).offset(x = 9.dp, y = (-5).dp))
        }
        if (labelSp != null) BarText(e, labelSp, dimmed)
    }
}

@Composable
private fun Rail(open: ShellDestination?, onDestination: (ShellDestination) -> Unit, assistant: AssistantItem, counts: Map<ShellDestination, Int>) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(
        modifier = Modifier
            .width(208.dp)
            .fillMaxHeight()
            .background(t.raised)
            .statusBarsPadding()
            .padding(vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CIRISSignet(modifier = Modifier.size(20.dp), tintColor = t.brand)
            Text("CIRIS", style = type.label, color = t.ink)
        }
        Spacer(Modifier.height(6.dp))
        for (d in ShellDestination.entries) {
            RailItem(destinationGlyph(d), localizedString(destinationLabelKey(d)), d.tag, on = d == open && !assistant.on, count = counts[d] ?: 0) {
                onDestination(d)
            }
        }
        // Under the five and apart from them, so its arriving once the assistant answers moves none of them.
        if (assistant.drawn) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                thickness = CirisShape.hairlineWidth, color = t.hairline,
            )
            RailItem(GlyphName.AGENT, localizedString(ASSISTANT_LABEL_KEY), ASSISTANT_TAG, on = assistant.on, onClick = assistant.onOpen)
        }
    }
}

@Composable
private fun RailItem(glyph: GlyphName, label: String, tag: String, on: Boolean, count: Int = 0, onClick: () -> Unit) {
    val t = CirisTheme.tokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(CirisShape.card)
            .background(if (on) t.sunken else t.raised)
            .testableClickable(tag, label) { onClick() }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph(glyph, tint = if (on) t.ink else t.dim, size = 18.dp)
        Text(label, style = CirisTheme.type.body, color = if (on) t.ink else t.dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (count > 0) Modifier.weight(1f) else Modifier)
        if (count > 0) CountMark(count, tag)
    }
}

/**
 * The AI assistant's item on the bar and the rail (CSD-149 §2.2): [drawn] where an AI assistant is attached (the probed
 * `ClientMode`, the one source), [on] while its conversation is open, and [onOpen] opens that conversation (CSD-010).
 */
private class AssistantItem(val drawn: Boolean, val on: Boolean, val onOpen: () -> Unit)

/** "AI assistant", the words the Chats row's AI mark already says, in all 29 locales. */
private const val ASSISTANT_LABEL_KEY = "mobile.source_agent"

/**
 * Me's entries or More's rows (CSD-149 §2.2, §2.11), or, with [entry], the list of the cards that entry holds, each
 * reached by today's tag (`nav_epistemic_<surface id>`). An entry that holds no card on this build is not drawn.
 */
@Composable
internal fun DestinationPage(
    destination: ShellDestination,
    entry: ShellEntry?,
    hasAgent: Boolean,
    onOpen: (Screen) -> Unit,
    /** Which edition the device is; a card whose routes it doesn't serve is no row here ([ShellEntry.cards]). */
    edition: NodeEdition = NodeEdition.UNKNOWN,
    /** This device's own setting, under its rows on More › this device: the router switch (CSD-150). */
    deviceSetting: @Composable () -> Unit = {},
    /** Who is blocked, above the rows on Me › Privacy (CSD-152 section 2.2). */
    blockedPeople: @Composable () -> Unit = {},
    /** How many things wait on a card (§2.5): beside the card, and beside the entry that holds it. */
    waiting: Map<NavSurface, Int> = emptyMap(),
    /** Whether this device names a feature word: an entry that needs one it does not name is no row ([ShellEntry.feature]). */
    serves: (String) -> Boolean = { true },
) {
    if (entry != null) {
        SurfaceList(
            entry.cards(hasAgent, edition), tag = "screen_${destination.id}_${entry.id}", onOpen = { onOpen(surfaceToScreen(it)) },
            footer = if (entry == ShellEntry.MORE_DEVICE) ({ deviceSetting(); AppVersionLine() }) else null,
            header = if (entry == ShellEntry.ME_PRIVACY) blockedPeople else null,
            badges = waiting,
        )
        return
    }
    val t = CirisTheme.tokens
    // A screen root (the registry's `screen` prefix): Me's or More's own page.
    val tag = "screen_${destination.id}"
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testable(tag)
            .testableVerticalScroll(name = tag)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (e in ShellEntry.of(destination, hasAgent, serves)) {
            ItemRow(
                glyph = GlyphName.CIRCLE,
                glyphTint = t.dim,
                title = localizedString(e.labelKey),
                chips = e.cards(hasAgent, edition).sumOf { waiting[it] ?: 0 }.takeIf { it > 0 }
                    ?.let { listOf(ai.ciris.mobile.shared.ui.primitives.ChipSpec(countWords(it), tag = WaitingTags.count(e.tag), tone = ai.ciris.mobile.shared.ui.theme.Tone.BRAND)) } ?: emptyList(),
                tag = e.tag,
                onClick = { onOpen(openEntry(e, hasAgent)) },
                // The sign of the card the entry begins with, as the page behind it draws it.
                leading = { androidx.compose.material3.Icon(e.surfaces.first().icon, contentDescription = null, tint = t.dim, modifier = Modifier.size(20.dp)) },
            )
        }
    }
}

/**
 * Which version of the app this device runs, on More › this device (CIRISClient#547), `txt_app_version`, so a person
 * asked "which version are you on" can answer. (The old grid's My things carried it as `shell_version`.)
 */
@Composable
internal fun AppVersionLine() {
    val t = CirisTheme.tokens
    val version = "v" + ai.ciris.mobile.shared.models.CLIENT_VERSION
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(localizedString("mobile.settings_version"), style = CirisTheme.type.body, color = t.dim)
        Text(version, style = CirisTheme.type.signed, color = t.mute, modifier = Modifier.testable("txt_app_version", version))
    }
}
