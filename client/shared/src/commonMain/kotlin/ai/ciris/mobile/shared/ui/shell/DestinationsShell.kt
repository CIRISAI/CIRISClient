package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.ShellEntry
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.compositeOver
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
    onStop: () -> Unit,
    /** A row the frame draws itself (§2.11, a card on the page an entry opens on) opens its screen. */
    onOpen: (Screen) -> Unit,
    /**
     * The opened thing's own name, where the screen alone does not say which thing is open: a group's page is one
     * screen for every group, and the top bar reads that group's name (CSD-103 §1). Null is the card's name.
     */
    openedName: String? = null,
    /** The notice under the top bar (CSD-146): drawn by the caller, absent when nothing holds. */
    notice: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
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
    val body: @Composable ColumnScope.() -> Unit = {
        // ONE TITLE (CSD-149 §2.1, 1): the top bar names the opened thing, and the header under it keeps the back
        // arrow. A screen that publishes its own title (a chat's name) keeps it in the header, under the destination.
        val opened = (openedName?.takeIf { it.isNotBlank() } ?: cardTitle(screen, open)).takeIf { publishedTitle.value == null }
        TopBar(open, opened, onStop, compact = !band.rail)
        // THE CONDITIONS NOTICE'S PLACE (CSD-149 §2.1, 2): shown under the top bar when it has something to say, and
        // absent otherwise. Its content is the shell `notice` CIRISConstitution ruled on 2026-12-19
        // (CIRISConstitution#251, registry draft 7), drawn by CSD-146 (NoticePlace.kt).
        notice()
        CardHeader(null, onBack, publishedTitle.value)
        // The other cards of the entry that opened this page are rows ON the page, its last (CSD-149 §2.11): the page
        // draws them where its own content ends, so nothing sits above what waits for the person's answer.
        val rows = pageRows(screen, hasAgent)
        val pageRowsSlot: (@Composable () -> Unit)? = if (rows.isEmpty()) null else ({ PageRows(rows, onOpen) })
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalShellCardTitle provides publishedTitle, LocalShellPageRows provides pageRowsSlot) { content() }
        }
    }
    if (band.rail) {
        Row(modifier = Modifier.fillMaxSize().background(t.ground)) {
            Rail(open, onDestination, assistant)
            VerticalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) { body() }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize().background(t.ground)) {
            Column(modifier = Modifier.weight(1f).fillMaxWidth()) { body() }
            if (!hostsComposer) BottomBar(open, onDestination, assistant)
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
    ShellDestination.CHATS -> GlyphName.SPEAK_UP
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
private fun TopBar(open: ShellDestination?, opened: String?, onStop: () -> Unit, compact: Boolean) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(t.ground)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (opened != null) {
            // The opened thing's name keeps the tag it had in the header: it is drawn once, here.
            ShellCardTitle(opened, Modifier.weight(1f))
        } else {
            Text(
                open?.let { localizedString(destinationLabelKey(it)) } ?: "CIRIS",
                style = type.title, color = t.ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        // The stop (CSD-145): always on screen, above the scroll, in the same place in every destination.
        Row(
            modifier = Modifier
                .clip(CirisShape.chip)
                .background(t.danger.copy(alpha = 0.10f).compositeOver(t.ground))
                .border(CirisShape.hairlineWidth, t.danger.copy(alpha = 0.45f).compositeOver(t.ground), CirisShape.chip)
                .testableClickable(NavTags.STOP_TAG, localizedString("nav.stop_everything")) { onStop() }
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
private fun BottomBar(open: ShellDestination?, onDestination: (ShellDestination) -> Unit, assistant: AssistantItem) {
    val t = CirisTheme.tokens
    Column(modifier = Modifier.fillMaxWidth().background(t.raised)) {
        HorizontalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            for (d in ShellDestination.entries) {
                BarItem(destinationGlyph(d), localizedString(destinationLabelKey(d)), d.tag, on = d == open && !assistant.on) {
                    onDestination(d)
                }
            }
            if (assistant.drawn) {
                BarItem(GlyphName.AGENT, localizedString(ASSISTANT_LABEL_KEY), ASSISTANT_TAG, on = assistant.on, onClick = assistant.onOpen)
            }
        }
    }
}

/** A bar label's size, and the floor it may shrink to so that its longest word fits on one line ([BarLabel]). */
internal const val BAR_LABEL_SP = 10f
internal const val BAR_LABEL_FLOOR_SP = 7f
private const val BAR_LABEL_STEP_SP = 0.5f

/**
 * Tests only: told how each bar label was laid out, last layout wins (`BottomBarNarrowTest`). Null in the app.
 */
internal object BarLabelProbe {
    var onLaid: ((label: String, fits: Boolean, sizeSp: Float) -> Unit)? = null
}

/**
 * Whether a bar label is drawn whole: nothing cut off ([TextLayoutResult.hasVisualOverflow]: a third line, or an ellipsis),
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

/**
 * A bar label drawn whole at any width (CIRISAgent run 50953197024: with the AI assistant's entry six labels share a
 * 320 dp phone, and "AI assistant" was cut to "AI assi…"). It may take two lines, and the bar grows with it; a word that
 * still does not fit on its line steps the size down, to [BAR_LABEL_FLOOR_SP] at the least. The words are never shortened
 * (the owner's ruling: "AI assistant", never "Assistant" alone).
 */
@Composable
internal fun BarLabel(label: String, color: androidx.compose.ui.graphics.Color) {
    var size by remember(label) { mutableStateOf(BAR_LABEL_SP) }
    Text(
        label,
        fontSize = size.sp, lineHeight = (size + 2f).sp,
        color = color,
        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        style = CirisTheme.type.label.copy(letterSpacing = 0.sp),
        onTextLayout = { r ->
            val fits = barLabelFits(r, label)
            if (!fits && size > BAR_LABEL_FLOOR_SP) size = maxOf(BAR_LABEL_FLOOR_SP, size - BAR_LABEL_STEP_SP)
            BarLabelProbe.onLaid?.invoke(label, fits, size)
        },
    )
}

@Composable
internal fun RowScope.BarItem(glyph: GlyphName, label: String, tag: String, on: Boolean, onClick: () -> Unit) {
    val t = CirisTheme.tokens
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(CirisShape.card)
            .testableClickable(tag, label) { onClick() }
            .padding(vertical = 4.dp)
            .alpha(if (on) 1f else 0.55f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Glyph(glyph, tint = if (on) t.brand else t.ink, size = 21.dp)
        BarLabel(label, if (on) t.brand else t.ink)
    }
}

@Composable
private fun Rail(open: ShellDestination?, onDestination: (ShellDestination) -> Unit, assistant: AssistantItem) {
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
            RailItem(destinationGlyph(d), localizedString(destinationLabelKey(d)), d.tag, on = d == open && !assistant.on) {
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
private fun RailItem(glyph: GlyphName, label: String, tag: String, on: Boolean, onClick: () -> Unit) {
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
        Text(label, style = CirisTheme.type.body, color = if (on) t.ink else t.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
) {
    if (entry != null) {
        SurfaceList(
            entry.cards(hasAgent), tag = "screen_${destination.id}_${entry.id}", onOpen = { onOpen(surfaceToScreen(it)) },
            footer = if (entry == ShellEntry.MORE_DEVICE) ({ AppVersionLine() }) else null,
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
        for (e in ShellEntry.of(destination, hasAgent)) {
            ItemRow(
                glyph = GlyphName.CIRCLE,
                glyphTint = t.dim,
                title = localizedString(e.labelKey),
                tag = e.tag,
                onClick = { onOpen(openEntry(e, hasAgent)) },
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
