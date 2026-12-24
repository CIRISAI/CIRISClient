package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.InstrumentTokens
import ai.ciris.mobile.shared.ui.theme.PaperTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * WHAT STANDS ON A PICTURE (CSD-134 §2.8): a round control, a notice, a name, a panel's frame. A picture can be white
 * or black, so nothing here stands on it bare: words and icons get a [plate], and the page a [shade] behind its top
 * line and its controls. `OverPictureContrastTest` holds 4.5 to 1 on a white picture and on a black one. The colours
 * are the dark ground's, in both of the person's themes.
 */
object OverPicture {
    val ink: Color get() = InstrumentTokens.ink
    val dim: Color get() = InstrumentTokens.dim
    /** The stage where there is no picture. */
    val stage: Color get() = InstrumentTokens.ground
    val tile: Color get() = InstrumentTokens.raised
    /** The ground of words over a picture. */
    val plate: Color get() = InstrumentTokens.ground.copy(alpha = PLATE)
    /** A control that is on, or not special. */
    val control: Color get() = InstrumentTokens.hairlineStrong.copy(alpha = 0.92f)
    /** Leaving, and nothing else. */
    val leave: Color get() = PaperTokens.danger
    val speaking: Color get() = InstrumentTokens.ok

    const val PLATE = 0.78f
    /** Under words that stand on the picture with no plate of their own: the top line, and the word under a control. */
    const val SHADE = 0.66f

    /** Dark from the page's edge over [solid] of its height, where the words are, and gone at its other end. */
    fun shade(top: Boolean, solid: Float): Brush {
        val dark = InstrumentTokens.ground.copy(alpha = SHADE)
        val s = solid.coerceIn(0f, 1f)
        return if (top) Brush.verticalGradient(0f to dark, s to dark, 1f to Color.Transparent)
        else Brush.verticalGradient(0f to Color.Transparent, 1f - s to dark, 1f to dark)
    }

    /** One of six quiet colours for a person without a picture: the same for the same key, everywhere. */
    fun colourOf(key: String): Color {
        val t = PaperTokens
        val all = listOf(t.circleSelf, t.circleFamily, t.circleNeighbours, t.circleOrgs, t.circleEveryone, t.brand)
        return all[((key.hashCode() % all.size) + all.size) % all.size]
    }
}

/** Two letters for a name: the first of its first and last word; one for a single word. */
fun initialsOf(name: String): String {
    val words = name.trim().split(' ', ' ', '-').filter { w -> w.any { it.isLetterOrDigit() } }
    fun first(w: String) = w.first { it.isLetterOrDigit() }.uppercaseChar().toString()
    return when (words.size) {
        0 -> "?"
        1 -> first(words[0])
        else -> first(words.first()) + first(words.last())
    }
}

/**
 * A person without a picture. The name stands beside it, so a screen reader hears it once. [name] is null for someone
 * nobody here can name: a question mark, and not the letters of "Someone in this room".
 */
@Composable
fun InitialsCircle(key: String, name: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(CircleShape).background(OverPicture.colourOf(key)),
    ) {
        // The circle does not grow with the text size, so its letters and the line they stand on do not either.
        val letters = with(LocalDensity.current) { (size * 0.36f).toSp() }
        Text(
            initialsOf(name.orEmpty()),
            color = OverPicture.ink,
            fontSize = letters,
            lineHeight = letters * 1.2f,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/**
 * A round control with its word under it. The word is the state too ("Unmute", "Start video"), and it is never cut: it
 * wraps, and the row it stands in wraps. At least 48 dp to press, the word included. [controlsHeight] counts with the
 * same measures.
 */
@Composable
fun RoundControl(
    glyph: GlyphName,
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Said to the runner on the tag, not drawn. */
    value: String? = null,
    danger: Boolean = false,
    /** The act this control undoes is on: a camera off, a sound muted, an open panel. */
    active: Boolean = false,
    /** A number on the control; [badgeSays] is what a screen reader hears for it. */
    badge: Int = 0,
    badgeSays: String? = null,
    size: Dp = 52.dp,
    /** What a screen reader hears where the word alone is short: "Share screen" for "Share". */
    says: String? = null,
    /** Without the word, where the page is too low for it: a screen reader hears it all the same. */
    wordless: Boolean = false,
) {
    val fill = if (danger) OverPicture.leave else if (active) OverPicture.ink else OverPicture.control
    val paint = if (active && !danger) OverPicture.stage else OverPicture.ink
    Box(
        modifier.sizeIn(minWidth = CONTROL_LEAST, minHeight = 48.dp).widthIn(max = LocalDensity.current.controlMost()),
        propagateMinConstraints = true,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CONTROL_TO_WORD),
            modifier = Modifier.clip(RoundedCornerShape(14.dp))
                .testableClickable(tag, value) { onClick() }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    if (says != null || wordless) contentDescription = says ?: label
                    if (badge > 0 && badgeSays != null) stateDescription = badgeSays
                }
                .padding(horizontal = CONTROL_SIDE, vertical = CONTROL_EDGE),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size).clip(CircleShape).background(fill)) {
                Glyph(glyph, tint = paint, size = size * 0.46f)
            }
            if (!wordless) Text(label, color = OverPicture.ink, style = controlWord(), textAlign = TextAlign.Center)
        }
        // On the control and not in it, where the control's own round corner would cut it. What it says, the control says.
        if (badge > 0) Box(Modifier.matchParentSize().clearAndSetSemantics { }, contentAlignment = Alignment.TopCenter) {
            Box(Modifier.padding(top = CONTROL_EDGE).size(size)) {
                // As wide as its line is high, so one digit stands in a circle at every text size.
                val line = 14.sp
                val least = with(LocalDensity.current) { line.toDp() }.coerceAtLeast(20.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp)
                        .sizeIn(minWidth = least, minHeight = least).clip(CircleShape).background(PaperTokens.brand)
                        .padding(horizontal = 5.dp),
                ) {
                    Text(if (badge > 99) "99+" else badge.toString(), color = OverPicture.ink, fontSize = 11.sp, lineHeight = line, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private val CONTROL_LEAST = 52.dp
private val CONTROL_EDGE = 2.dp
private val CONTROL_SIDE = 1.dp
private val CONTROL_TO_WORD = 5.dp
private fun Density.controlMost(): Dp = 116.dp * fontScale.coerceAtLeast(1f)

@Composable
private fun controlWord(): TextStyle = CirisTheme.type.body.copy(fontSize = 12.sp, lineHeight = 15.sp)

/** How high a row of controls with circles of [circle] is without a word under them. */
fun controlsHeight(circle: Dp): Dp = circle + CONTROL_EDGE * 2

/**
 * How high the controls get with [labels] under them, in rows [width] wide, [gap] between two controls and [between] two
 * rows. [each] is how wide every one is where they share a row evenly, null where each is as wide as its word.
 */
@Composable
fun controlsHeight(labels: List<String>, width: Dp, circle: Dp, gap: Dp, between: Dp, each: Dp?): Dp {
    val measurer = rememberTextMeasurer()
    val style = controlWord()
    val density = LocalDensity.current
    return remember(labels, width, circle, gap, between, each, style, density) {
        with(density) {
            val most = Constraints(maxWidth = ((each ?: controlMost()) - CONTROL_SIDE * 2).roundToPx().coerceAtLeast(1))
            var done = 0.dp
            var row = 0.dp
            var x = 0.dp
            for (label in labels) {
                val word = measurer.measure(label, style, constraints = most).size
                val own = each ?: maxOf(CONTROL_LEAST, word.width.toDp() + CONTROL_SIDE * 2)
                if (x > 0.dp && x + gap + own > width) { done += row + between; row = 0.dp; x = own } else x += if (x > 0.dp) gap + own else own
                row = maxOf(row, controlsHeight(circle) + CONTROL_TO_WORD + word.height.toDp())
            }
            done + row
        }
    }
}

/**
 * Whether every one of [labels] can stand under a control [width] wide without a word broken in the middle. Between two
 * words, and in scripts that write no spaces, a line may end where it likes.
 */
@Composable
fun controlWordsFit(labels: List<String>, width: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val style = controlWord()
    val density = LocalDensity.current
    return remember(labels, width, style, density) {
        val most = with(density) { (width - CONTROL_SIDE * 2).roundToPx() }.coerceAtLeast(1)
        labels.all { label ->
            val laid = measurer.measure(label, style, constraints = Constraints(maxWidth = most))
            (0 until laid.lineCount - 1).none { line ->
                val end = laid.getLineEnd(line)
                end in 1 until label.length && label[end - 1].isLetter() && label[end].isLetter() && !label[end].breaksAnywhere()
            }
        }
    }
}

/** Thai to Burmese, Khmer, and Chinese, Japanese and Korean. */
private fun Char.breaksAnywhere(): Boolean = code in 0x0E00..0x109F || code in 0x1780..0x17FF || code >= 0x2E80

/** A short act in words, on a plate of its own: a notice's button, "2 more". [note] is what is sent with it, said at the press. */
@Composable
fun PlateButton(label: String, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: String? = null, note: String? = null) {
    Column(
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(10.dp)).background(OverPicture.control)
            .testableClickable(tag, value) { onClick() }
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = OverPicture.ink, style = CirisTheme.type.body, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        if (note != null) Text(note, color = OverPicture.ink, style = controlWord(), textAlign = TextAlign.Center)
    }
}

/** Words on a picture: a name on a tile, "Not saved". [small] is for a tile as narrow as a strip's under the stage, so that a name is whole there. */
@Composable
fun PlateText(text: String, modifier: Modifier = Modifier, glyph: GlyphName? = null, maxLines: Int = 1, small: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.clip(RoundedCornerShape(if (small) 6.dp else 8.dp)).background(OverPicture.plate)
            .padding(horizontal = if (small) 4.dp else 8.dp, vertical = plateEdge(small)),
    ) {
        if (glyph != null) Glyph(glyph, tint = OverPicture.ink, size = 14.dp)
        Text(
            text, color = OverPicture.ink, fontSize = if (small) 11.sp else 13.sp, lineHeight = plateLine(small),
            letterSpacing = if (small) 0.sp else TextUnit.Unspecified, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun plateEdge(small: Boolean): Dp = if (small) 2.dp else 4.dp
private fun plateLine(small: Boolean): TextUnit = if (small) 14.sp else 17.sp

/** How high a [PlateText] is with [lines] of words. */
@Composable
fun plateHeight(small: Boolean, lines: Int = 1): Dp = with(LocalDensity.current) { plateLine(small).toDp() } * lines + plateEdge(small) * 2

/**
 * ONE NOTICE: what is so, in words, with its one act beside it and how many more there are. A screen reader hears it
 * when it changes, and not again while it stands.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoticePlate(
    text: String,
    modifier: Modifier = Modifier,
    act: (@Composable () -> Unit)? = null,
    more: (@Composable () -> Unit)? = null,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        // Beside the words where both fit in about two lines, under them where they do not.
        val narrow = maxWidth < 480.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        val plate = Modifier.widthIn(max = 720.dp).clip(RoundedCornerShape(14.dp)).background(OverPicture.tile)
        if (narrow) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = plate.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                // Only the words scroll: the act stays in sight.
                NoticeWords(text, Modifier.weight(1f, fill = false).testableVerticalScroll(name = "call_notice"))
                if (act != null || more != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { act?.invoke(); more?.invoke() }
                }
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = plate.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                NoticeWords(text, Modifier.weight(1f, fill = false))
                act?.invoke()
                more?.invoke()
            }
        }
    }
}

@Composable
private fun NoticeWords(text: String, modifier: Modifier) = Text(
    text,
    color = OverPicture.ink,
    style = CirisTheme.type.body,
    modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

/** The frame of a panel beside or over the stage: its name, a close, and what is in it, reached by scrolling. */
@Composable
fun PanelFrame(
    title: String,
    tag: String,
    closeTag: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    /** False for content with a scroll of its own: a list, the chat. */
    scrolls: Boolean = true,
    /** The edges of the window the panel stands at: what is in it keeps clear of the system's bars there. */
    edges: WindowInsetsSides = WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
    /** False where the panel is too low for its name and close: the control that opened it closes it. */
    head: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = CirisTheme.tokens
    Column(modifier.background(t.ground).testable(tag, value).windowInsetsPadding(WindowInsets.safeDrawing.only(edges))) {
        if (head) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
        ) {
            Text(title, style = CirisTheme.type.title, color = t.ink, modifier = Modifier.weight(1f).semantics { heading() })
            val close = localizedString("mobile.common_close")
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(48.dp).clip(CircleShape).testableClickable(closeTag) { onClose() }
                    .semantics { role = Role.Button; contentDescription = close },
            ) { Glyph(GlyphName.XMARK, tint = t.dim, size = 20.dp) }
        }
        // Words in here that name no colour of their own are in the person's ink: nothing else gives a page one, and black
        // is no colour for words on the dark ground.
        CompositionLocalProvider(LocalContentColor provides t.ink) {
            if (scrolls) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f).testableVerticalScroll(name = tag).padding(horizontal = 16.dp, vertical = 8.dp),
                    content = content,
                )
            } else {
                Column(Modifier.fillMaxWidth().weight(1f).fillMaxHeight(), content = content)
            }
        }
    }
}
