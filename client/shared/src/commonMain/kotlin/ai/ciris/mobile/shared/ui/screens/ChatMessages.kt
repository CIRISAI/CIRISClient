package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.typedStyle
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.InitialsCircle
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ownMessageGround
import ai.ciris.mobile.shared.ui.theme.warningGround
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * THE MESSAGES, DRAWN (CSD-091 §2.5). Everything here is drawn from plain values: no view model and no wire type.
 * What stands on a message is what a person needs to read it, and what changes what they should think of it. What proves
 * it is behind its menu, in Details.
 */
data class MessageLook(
    val id: String,
    val own: Boolean,
    /** Null: withdrawn, held, or it did not open, and then [instead] says so. */
    val words: String?,
    /** The first of a run, in a room of more than two, or whenever an AI wrote it: who. Null draws none. */
    val who: String? = null,
    /** What the circle beside a run is coloured by; null draws no circle (one's own, and a chat of two). An AI has its own mark. */
    val circle: String? = null,
    /** Whose initials stand in it; null for somebody nobody here can name. */
    val circleName: String? = null,
    val moderates: String? = null,
    val ai: Boolean = false,
    val first: Boolean = true,
    val last: Boolean = true,
    /** Under the last of a run: "14:05". */
    val time: String? = null,
    /** After the time: "Edited". */
    val also: String? = null,
    /** The words it answers. */
    val answers: String? = null,
    /** The same as a sentence, for a screen reader: "In reply to: …". */
    val answersSays: String? = answers,
    /** In place of the words. */
    val instead: String? = null,
    /** Something is wrong with it: it did not check out. Drawn loud, never in Details. */
    val alarm: String? = null,
    /** "Sending…", or "Not sent" with why. */
    val unsent: String? = null,
    val failed: Boolean = false,
    val file: FileLook? = null,
    val picture: PictureLook? = null,
    /** Two to four photos sent together, in place of [picture]. */
    val block: List<BlockLook> = emptyList(),
)

/** One photo of a block: its own picture, its own menu, and a press that opens it. */
class BlockLook(val id: String, val picture: PictureLook, val acts: List<MessageAct>, val onOpen: () -> Unit)

/** A file on a message: what it is, its name and size, and Open. */
data class FileLook(val name: String, val size: String, val glyph: GlyphName, val open: String?)

/**
 * A picture's place: [ratio] is known before the picture is, so nothing moves when it comes. Until then [soft], what its
 * thumbhash looks like, and [waiting] in words; [part] of it is there, where the device says how much.
 */
data class PictureLook(val name: String, val ratio: Float, val image: ImageBitmap?, val waiting: String? = null, val soft: ImageBitmap? = null, val part: Float? = null)

private val CIRCLE = 28.dp

/** A mark grows with the words beside it, up to half as much again: beside text twice as large it was hard to see. */
@Composable
internal fun grown(size: Dp): Dp = size * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
private val ROUND = 16.dp
private val TIGHT = 5.dp

/** The day's own line. */
@Composable
fun DayLine(day: String, tag: String) {
    Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        Text(day, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, color = CirisTheme.tokens.mute, modifier = Modifier.testable(tag, day))
    }
}

/** What happened in the room, in one quiet line: a call, a file somebody added, the device's own note. */
@Composable
fun NoteLine(text: String, tag: String, act: (@Composable () -> Unit)? = null, wrong: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center, color = if (wrong) CirisTheme.tokens.danger else CirisTheme.tokens.dim, modifier = Modifier.weight(1f, fill = false).testable(tag, text))
        act?.invoke()
    }
}

/** What a person can do with one message. [why]: drawn, and off, with the reason. */
class MessageAct(val tag: String, val says: String, val why: String? = null, val danger: Boolean = false, val act: () -> Unit)

/**
 * One message and its menu. A tap does nothing: people tap while they scroll and read. The menu opens by a long press, by
 * a right click, by the "…" that shows beside it under a pointer and on keyboard focus, and as an action of a screen reader.
 */
@Composable
fun MessageBubble(
    m: MessageLook,
    acts: List<MessageAct> = emptyList(),
    /** The words are open to be selected in part ([onSelected] ends that). */
    selecting: Boolean = false,
    onSelected: () -> Unit = {},
    onOpenFile: () -> Unit = {},
    onOpenPicture: () -> Unit = {},
    onOpenAnswered: (() -> Unit)? = null,
    under: (@Composable () -> Unit)? = null,
) {
    val t = CirisTheme.tokens
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val more = localizedString("mobile.chat_more")
    val circle = grown(CIRCLE)
    val pointer = remember { getPlatform() == Platform.DESKTOP || getPlatform() == Platform.WEB }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if (m.first) 10.dp else 2.dp).hoverable(source)) {
        // A long line is hard to read: on a wide window a message is a column of its own, not the window's width.
        val most: Dp = minOf(maxWidth * 0.82f, 520.dp)
        Row(Modifier.align(if (m.own) Alignment.CenterEnd else Alignment.CenterStart), verticalAlignment = Alignment.Bottom) {
            if (!m.own && (m.circle != null || m.ai)) {
                Box(Modifier.width(circle)) {
                    if (m.last) { if (m.ai) AssistantMark(circle) else InitialsCircle(m.circle!!, m.circleName, circle) }
                }
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = if (m.own) Alignment.End else Alignment.Start) {
                if (m.first && m.who != null) {
                    Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 3.dp)) {
                        Text(m.who, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = t.dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).alignByBaseline())
                        m.moderates?.let {
                            Text(" $it", fontSize = 12.sp, lineHeight = 16.sp, color = t.dim, maxLines = 1, modifier = Modifier.alignByBaseline().testable("chat_msg_duty_badge_${m.id}", it))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val dots: @Composable () -> Unit = {
                        if (acts.isNotEmpty() && (pointer || hovered)) {
                            Box(
                                Modifier.size(grown(32.dp)).alpha(if (hovered || focused || open) 1f else 0f).onFocusChanged { focused = it.isFocused }.clip(CircleShape)
                                    .testableClickable("btn_chat_message_more.${m.id}", more) { open = true },
                                contentAlignment = Alignment.Center,
                            ) { Glyph(GlyphName.MORE, size = grown(18.dp), tint = t.dim, contentDescription = more) }
                        }
                    }
                    if (m.own) dots()
                    Box(Modifier.weight(1f, fill = false)) {
                        Bubble(m, most, acts.isNotEmpty(), more, { open = true }, selecting, onSelected, onOpenFile, onOpenPicture, onOpenAnswered)
                        MessageMenu(open, { open = false }, acts)
                    }
                    if (!m.own) dots()
                }
                m.unsent?.let {
                    Text(it, fontSize = 12.sp, lineHeight = 16.sp, color = if (m.failed) t.danger else t.dim, fontWeight = if (m.failed) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.widthIn(max = most).padding(horizontal = 12.dp, vertical = 3.dp))
                }
                under?.invoke()
                val stamp = listOfNotNull(m.time.takeIf { m.last }, m.also).joinToString(" · ")
                if (stamp.isNotEmpty()) {
                    Text(stamp, fontSize = 11.sp, lineHeight = 15.sp, color = t.mute, modifier = Modifier.padding(horizontal = 12.dp).padding(top = 3.dp).testable("txt_chat_time.${m.id}", stamp))
                }
            }
        }
    }
}

@Composable
internal fun MessageMenu(open: Boolean, close: () -> Unit, acts: List<MessageAct>) {
    val t = CirisTheme.tokens
    DropdownMenu(expanded = open, onDismissRequest = close) {
        acts.forEach { a ->
            DropdownMenuItem(
                enabled = a.why == null,
                text = {
                    Column {
                        Text(a.says, color = if (a.danger && a.why == null) t.danger else Color.Unspecified)
                        a.why?.let { Text(it, fontSize = 11.sp, lineHeight = 15.sp, color = t.dim, modifier = Modifier.testable("${a.tag}_why", it)) }
                    }
                },
                onClick = { close(); a.act() },
                modifier = Modifier.testableClickable(a.tag, a.says, enabled = a.why == null) { close(); a.act() },
            )
        }
    }
}

/** An AI assistant's own mark, where a person has a circle: another shape, and no letters, so it is never taken for one. */
@Composable
fun AssistantMark(size: Dp) {
    val t = CirisTheme.tokens
    val shape = RoundedCornerShape(size * 0.28f)
    Box(Modifier.size(size).clip(shape).background(t.sunken).border(1.dp, t.hairlineStrong, shape), contentAlignment = Alignment.Center) {
        Glyph(GlyphName.ASSISTANT, size = size * 0.64f, tint = t.dim)
    }
}

/** A mark that stands on the first line of the words beside it, however large they are. */
@Composable
private fun LineMark(glyph: GlyphName, line: TextUnit, tint: Color) {
    val high = with(LocalDensity.current) { line.toDp() }
    Box(Modifier.height(high).padding(end = 6.dp), contentAlignment = Alignment.Center) { Glyph(glyph, size = high * 0.8f, tint = tint) }
}

private fun lined(size: TextUnit, line: TextUnit) =
    TextStyle(fontSize = size, lineHeight = line, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

@Composable
private fun Bubble(
    m: MessageLook, most: Dp, hasMenu: Boolean, menuSays: String, onMenu: () -> Unit, selecting: Boolean, onSelected: () -> Unit,
    onOpenFile: () -> Unit, onOpenPicture: () -> Unit, onOpenAnswered: (() -> Unit)?,
) {
    val t = CirisTheme.tokens
    // The corner on the speaker's side is drawn in where the run goes on, so a run reads as one.
    // A picture alone is round on every side: a corner drawn in would cut it.
    val bare = (m.picture != null || m.block.isNotEmpty()) && m.words == null && m.answers == null && m.alarm == null && m.instead == null && m.file == null
    val shape = if (bare) RoundedCornerShape(ROUND) else if (m.own) RoundedCornerShape(topStart = ROUND, bottomStart = ROUND, topEnd = if (m.first) ROUND else TIGHT, bottomEnd = if (m.last) ROUND else TIGHT)
    else RoundedCornerShape(topEnd = ROUND, bottomEnd = ROUND, topStart = if (m.first) ROUND else TIGHT, bottomStart = if (m.last) ROUND else TIGHT)
    val fill = when {
        m.alarm != null || m.failed -> t.warningGround()
        m.own -> t.ownMessageGround(MaterialTheme.colorScheme.primary)
        else -> t.raised
    }
    val edge = when {
        m.alarm != null || m.failed -> t.danger
        m.own -> null
        else -> t.hairline
    }
    val menu = if (!hasMenu) Modifier else Modifier
        .testableWithHandler("card_menu_${m.id}") { onMenu() }
        .semantics { customActions = listOf(CustomAccessibilityAction(menuSays) { onMenu(); true }) }
        .opensMenu(onMenu)
    Column(Modifier.widthIn(max = most).clip(shape).background(fill).then(if (edge == null) Modifier else Modifier.border(1.dp, edge, shape)).then(menu)) {
        m.picture?.let { p -> Picture(p, "media_chat_picture.${m.id}", most, onOpenPicture) }
        if (m.block.isNotEmpty()) PhotoBlock(m.block, menuSays, minOf(most, 340.dp))
        if (m.alarm != null || m.answers != null || m.words != null || m.instead != null || m.file != null) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                m.alarm?.let {
                    Row(Modifier.unopened(m, it)) {
                        LineMark(GlyphName.WARNING, 19.sp, t.danger)
                        Text(it, style = lined(14.sp, 19.sp), fontWeight = FontWeight.SemiBold, color = t.danger)
                    }
                }
                m.answers?.let { Answered(it, m.answersSays ?: it, m.id, onOpenAnswered) }
                m.words?.let { if (selecting) SelectedWords(it, onSelected) else Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = t.ink) }
                m.instead?.let { Text(it, fontSize = 14.sp, lineHeight = 20.sp, fontStyle = FontStyle.Italic, color = t.dim, modifier = Modifier.unopened(m, it)) }
                m.file?.let { Carried(it, m.id, onOpenFile) }
            }
        }
    }
}

/** Why there are no words, as the runner reads it. */
private fun Modifier.unopened(m: MessageLook, says: String): Modifier = testable("chat_msg_unopened_${m.id}", says)

/** A long press of a finger, or a right click. The press goes no further, so nothing else answers it. */
private fun Modifier.opensMenu(onMenu: () -> Unit): Modifier = this
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; onMenu() }
            }
        }
    }
    .pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse || awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
            onMenu()
            do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
        }
    }

/** The words with all of them selected, to be cut down to a part and copied by the platform's own means. */
@Composable
private fun SelectedWords(words: String, onDone: () -> Unit) {
    val t = CirisTheme.tokens
    var value by remember(words) { mutableStateOf(TextFieldValue(words, TextRange(0, words.length))) }
    val focus = remember { FocusRequester() }
    var had by remember { mutableStateOf(false) }
    BasicTextField(
        value, { value = it }, readOnly = true, textStyle = typedStyle(words, TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = t.ink), KeyboardType.Text),
        modifier = Modifier.focusRequester(focus).onFocusChanged { if (it.isFocused) had = true else if (had) onDone() },
    )
    LaunchedEffect(words) { focus.requestFocus() }
}

/** The words this message answers, beside a line of their own; a press goes to them. */
@Composable
private fun Answered(words: String, says: String, id: String, onOpen: (() -> Unit)?) {
    val t = CirisTheme.tokens
    val tag = "txt_chat_reply_to.$id"
    val press = if (onOpen == null) Modifier.testable(tag, says) else Modifier.testableClickable(tag, says) { onOpen() }
    Row(press.semantics { contentDescription = says }.height(IntrinsicSize.Min).padding(bottom = 2.dp)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(t.hairlineStrong))
        Text(words, fontSize = 13.sp, lineHeight = 17.sp, color = t.dim, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Carried(f: FileLook, id: String, onOpen: () -> Unit) {
    val t = CirisTheme.tokens
    val says = listOf(f.name, f.size).filter { it.isNotBlank() }.joinToString(" · ")
    // Beside large text Open would leave the name no room: it stands under it then.
    val under = LocalDensity.current.fontScale > 1.3f
    val open: @Composable () -> Unit = {
        f.open?.let {
            Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testableClickable("btn_chat_attachment_$id", it) { onOpen() }, contentAlignment = Alignment.Center) {
                Text(it, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = t.brand)
            }
        }
    }
    Column(Modifier.testable("txt_chat_inline_file.$id", says)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.sizeIn(minHeight = 44.dp)) {
            Box(Modifier.size(grown(36.dp)).clip(RoundedCornerShape(8.dp)).background(t.sunken), contentAlignment = Alignment.Center) {
                Glyph(f.glyph, size = grown(20.dp), tint = t.dim)
            }
            Column(Modifier.padding(horizontal = 10.dp).weight(1f, fill = false)) {
                if (f.name.isNotEmpty()) FileName(f.name, id)
                // A number and its unit stay in their order in a line that runs the other way.
                if (f.size.isNotEmpty()) Text("\u2066${f.size}\u2069", fontSize = 12.sp, lineHeight = 16.sp, color = t.mute)
            }
            if (!under) open()
        }
        if (under) open()
    }
}

/** A file's name on two lines at most ([nameOnTwoLines]). */
@Composable
private fun FileName(name: String, id: String) {
    val style = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, color = CirisTheme.tokens.ink)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints {
        val room = constraints.maxWidth
        val shown = remember(name, room, density) { nameOnTwoLines(name) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= room } }
        Text(shown, style = style, maxLines = 2, modifier = Modifier.testable("txt_chat_file_name.$id", shown.replace("\n", "")))
    }
}

/**
 * [name] on one line where it [fits] one, else on two: broken before its ending, or before that at a hyphen, a low line or a
 * space, and never within the ending, which says what it is. One too long for two is cut between them.
 */
internal fun nameOnTwoLines(name: String, fits: (String) -> Boolean): String {
    if (fits(name)) return name
    val dot = name.lastIndexOf('.').takeIf { it > 0 && name.length - it <= 9 } ?: name.length
    fun whole(at: Int) = at in 1 until name.length && !name[at].isLowSurrogate()
    fun works(at: Int) = whole(at) && fits(name.take(at)) && fits(name.substring(at))
    ((dot downTo 1).firstOrNull { (it == dot || name[it - 1] in "-_ ") && works(it) } ?: (dot downTo 1).firstOrNull(::works))
        ?.let { return name.take(it) + "\n" + name.substring(it) }
    val head = (dot downTo 1).firstOrNull { whole(it) && fits(name.take(it)) } ?: 0
    val tail = (head + 1 until name.length).firstOrNull { whole(it) && fits("…" + name.substring(it)) } ?: dot.coerceAtMost(name.length - 1)
    return name.take(head) + "\n…" + name.substring(tail)
}

/** Two beside each other, three as a large one and two small, four in a square: its size is the block's own, so nothing moves. */
@Composable
private fun PhotoBlock(all: List<BlockLook>, menuSays: String, wide: Dp) {
    val gap = 3.dp
    val high = when (all.size) { 2 -> wide * 0.62f; 3 -> wide * 0.75f; else -> wide }
    val half = (high - gap) / 2
    Row(Modifier.width(wide).height(high), horizontalArrangement = Arrangement.spacedBy(gap)) {
        val columns = when (all.size) { 2 -> listOf(all.take(1), all.drop(1)); 3 -> listOf(all.take(1), all.drop(1)); else -> listOf(listOf(all[0], all[2]), listOf(all[1], all[3])) }
        columns.forEachIndexed { n, column ->
            Column(Modifier.weight(if (all.size == 3 && n == 0) 1.6f else 1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                column.forEach { p -> BlockCell(p, menuSays, Modifier.fillMaxWidth().height(if (column.size == 1) high else half)) }
            }
        }
    }
}

/** The photos of one row that is no message: one in its own shape, up to four as a block, each with its menu. */
@Composable
internal fun PhotosHere(all: List<BlockLook>, menuSays: String) = BoxWithConstraints {
    val wide = minOf(maxWidth, 340.dp)
    val one = all.singleOrNull()
    Box(Modifier.clip(RoundedCornerShape(12.dp))) {
        if (one == null) PhotoBlock(all, menuSays, wide)
        else one.picture.ratio.coerceIn(0.6f, 2.2f).let { r -> BlockCell(one, menuSays, Modifier.width(minOf(wide, 380.dp * r)).aspectRatio(r)) }
    }
}

@Composable
private fun BlockCell(p: BlockLook, menuSays: String, size: Modifier) {
    var open by remember(p.id) { mutableStateOf(false) }
    val menu = if (p.acts.isEmpty()) Modifier else Modifier
        .testableWithHandler("card_menu_${p.id}") { open = true }
        .semantics { customActions = listOf(CustomAccessibilityAction(menuSays) { open = true; true }) }
        .opensMenu { open = true }
    Box(size.testable("media_chat_photo.${p.id}", p.picture.name).then(menu)) {
        PictureIn(p.picture, "media_chat_picture.${p.id}", Modifier.fillMaxWidth().fillMaxHeight(), small = true, onOpen = p.onOpen)
        MessageMenu(open, { open = false }, p.acts)
    }
}

/** The room it takes is the picture's from the first moment; until it is there, a calm ground and a word or two. */
@Composable
private fun Picture(p: PictureLook, tag: String, most: Dp, onOpen: () -> Unit) {
    val ratio = p.ratio.coerceIn(0.6f, 2.2f)
    val wide = minOf(most, 340.dp, 380.dp * ratio)
    PictureIn(p, tag, Modifier.width(wide).aspectRatio(ratio), small = false, onOpen = onOpen)
}

/** A picture in [size], cut to it. [small]: in a cell of a block, where only the line that fills says how much is there. */
@Composable
private fun PictureIn(p: PictureLook, tag: String, size: Modifier, small: Boolean, onOpen: () -> Unit) {
    val t = CirisTheme.tokens
    Box(size.clipToBounds().background(t.sunken).testableClickable(tag, p.name, enabled = p.image != null) { onOpen() }, contentAlignment = Alignment.Center) {
        if (p.image != null) Image(p.image, contentDescription = p.name, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(), filterQuality = FilterQuality.Medium)
        else {
            p.soft?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize()) }
            // On a ground of its own: whatever colours stand behind it, the words can be read.
            p.waiting?.let {
                Column(Modifier.padding(if (small) 6.dp else 12.dp).clip(RoundedCornerShape(8.dp)).background(t.raised).padding(horizontal = if (small) 6.dp else 10.dp, vertical = if (small) 4.dp else 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(it, fontSize = if (small) 11.sp else 13.sp, lineHeight = if (small) 14.sp else 17.sp, textAlign = TextAlign.Center, color = t.dim, modifier = Modifier.testable("txt_$tag", it))
                    p.part?.let { part ->
                        Box(Modifier.padding(top = if (small) 4.dp else 6.dp).width(if (small) 56.dp else 120.dp).height(if (small) 3.dp else 4.dp).clip(RoundedCornerShape(2.dp)).background(t.hairline)) {
                            Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(t.brand))
                        }
                    }
                }
            }
        }
    }
}

/** What a field and its controls are called: the chat's, and those of Notes to self. */
class FieldTags(
    val input: String, val send: String, val attach: String, val photo: String, val file: String,
    /** Why Send is off; of a text that replaces another, [replaceReason]. */
    val sendReason: String, val replaceReason: String,
)

val CHAT_FIELD = FieldTags("input_chat_body", "btn_chat_send", "btn_chat_attach", "btn_chat_photo", "btn_chat_attach_file", "txt_chat_send_reason", "txt_chat_save_replace_reason")

/**
 * The field and Send, of the chat and of Notes to self. An empty field says in itself what is missing ([hint]), so nothing else has to; any other reason
 * Send is off ([off]) stands under it.
 */
@Composable
fun ChatField(
    draft: String, hint: String, canSend: Boolean, off: String?, onDraft: (String) -> Unit, onSend: () -> Unit, sendSays: String,
    attachSays: String?, onAttach: () -> Unit = {}, enabled: Boolean = true, replacing: Boolean = false,
    /** Where photos can be sent, the sign opens two: this, and [onAttach] as File. Null: it goes to the files at once. */
    onPhoto: (() -> Unit)? = null,
    /** False while photos wait over the field for the choice how to send them: two ways to send at once would leave open which does what. */
    sends: Boolean = true,
    tags: FieldTags = CHAT_FIELD,
) {
    val t = CirisTheme.tokens
    rememberTextInputDriver(tags.input, draft, enabled = enabled, onValueChange = onDraft)
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (attachSays != null) {
                Box(
                    Modifier.size(grown(48.dp)).clip(CircleShape).testableClickable(tags.attach, attachSays, enabled = enabled) { if (onPhoto == null) onAttach() else choosing = true }, contentAlignment = Alignment.Center,
                ) {
                    Glyph(GlyphName.PAPERCLIP, size = grown(22.dp), tint = t.dim, contentDescription = attachSays)
                    if (onPhoto != null) MessageMenu(choosing, { choosing = false }, listOf(
                        MessageAct(tags.photo, localizedString("mobile.chat_photo"), act = onPhoto),
                        MessageAct(tags.file, localizedString("mobile.chat_attach_file"), act = onAttach),
                    ))
                }
            }
            BasicTextField(
                draft, onDraft, enabled = enabled, textStyle = typedStyle(draft, TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = t.ink), KeyboardType.Text), cursorBrush = SolidColor(t.brand), maxLines = 6,
                modifier = Modifier.weight(1f).semantics { contentDescription = hint }.testable(tags.input, draft),
                // The reason Send is off stands in the empty field, where nothing else is wrong.
                decorationBox = { field -> FieldFrame(hint.takeIf { draft.isEmpty() }, isTheReason = off == null, if (replacing) tags.replaceReason else tags.sendReason, field) },
            )
            if (sends) Spacer(Modifier.width(8.dp))
            if (sends) Box(
                Modifier.size(grown(48.dp)).clip(CircleShape).background(if (canSend) t.ownMessageGround(MaterialTheme.colorScheme.primary) else t.sunken)
                    .semantics { stateDescription = if (canSend) "" else off ?: hint }
                    .testableClickable(tags.send, sendSays, enabled = canSend) { onSend() },
                contentAlignment = Alignment.Center,
            ) { Glyph(GlyphName.SEND, size = grown(22.dp), tint = if (canSend) t.ink else t.mute, contentDescription = sendSays) }
        }
        if (off != null) Text(off, fontSize = 12.sp, lineHeight = 16.sp, color = t.dim, modifier = Modifier.padding(start = 16.dp, top = 4.dp).testable(if (replacing) tags.replaceReason else tags.sendReason, off))
    }
}

@Composable
private fun FieldFrame(hint: String?, isTheReason: Boolean, reasonTag: String, field: @Composable () -> Unit) {
    val t = CirisTheme.tokens
    val round = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).clip(round).background(t.raised).border(1.dp, t.hairlineStrong, round).padding(horizontal = 16.dp, vertical = 13.dp)) {
        if (hint != null) Text(hint, fontSize = 15.sp, lineHeight = 21.sp, color = t.mute, modifier = if (isTheReason) Modifier.testable(reasonTag, hint) else Modifier)
        field()
    }
}

/**
 * A step on where the text is cut, up to [last]. The same function as long as neither changes: Compose throws a text's measured
 * layout away whenever it is handed another one, and a text drawn before it is measured again ends the app (the bottom bar's
 * labels, an iPhone, 2026-12-25). The lines come as a new list at every redrawing.
 */
@Composable
internal fun rememberNextWhenCut(step: androidx.compose.runtime.MutableState<Int>, last: Int): (androidx.compose.ui.text.TextLayoutResult) -> Unit =
    remember(step, last) { { r -> if (r.hasVisualOverflow && step.value < last) step.value++ } }

/**
 * Who is in the room, on one line that is never cut: the first of [lines] that fits it, the last one on two where none does.
 * They go from the names to the numbers.
 */
@Composable
fun WhoLine(lines: List<String>, tag: String) {
    // Not measured beforehand: the bar it stands in asks for its intrinsic width.
    var room by remember { mutableStateOf(0) }
    val step = remember(lines, room) { mutableStateOf(0) }
    val at = step.value
    val line = lines[at]
    Box(Modifier.fillMaxWidth().onSizeChanged { room = it.width }) {
        Text(
            line, fontSize = 12.sp, lineHeight = 16.sp, color = CirisTheme.tokens.dim, maxLines = if (at == lines.lastIndex) 2 else 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = rememberNextWhenCut(step, lines.lastIndex),
            modifier = Modifier.testable(tag, line),
        )
    }
}
