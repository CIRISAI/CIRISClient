package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.InitialsCircle
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
    /** What the circle beside a run is coloured by; null draws no circle (one's own, and a chat of two). */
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
    val answers: String? = null,
    /** In place of the words. */
    val instead: String? = null,
    /** Something is wrong with it: it did not check out. Drawn loud, never in Details. */
    val alarm: String? = null,
    /** "Sending…", or "Not sent" with why. */
    val unsent: String? = null,
    val failed: Boolean = false,
    val file: FileLook? = null,
    val picture: PictureLook? = null,
)

/** A file on a message: what it is, its name and size, and Open. */
data class FileLook(val name: String, val size: String, val glyph: GlyphName, val open: String?)

/** A picture's place: [ratio] is known before the picture is, so nothing moves when it comes. */
data class PictureLook(val name: String, val ratio: Float, val image: ImageBitmap?, val waiting: String? = null)

private val CIRCLE = 28.dp
private val ROUND = 16.dp
private val TIGHT = 5.dp

/** The day's own line. */
@Composable
fun DayLine(day: String, tag: String) {
    Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        Text(day, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = CirisTheme.tokens.mute, modifier = Modifier.testable(tag, day))
    }
}

/** What happened in the room, in one quiet line: a call, a file somebody added, the device's own note. */
@Composable
fun NoteLine(text: String, tag: String, act: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 12.sp, color = CirisTheme.tokens.dim, modifier = Modifier.weight(1f, fill = false).testable(tag, text))
        act?.invoke()
    }
}

@Composable
fun MessageBubble(m: MessageLook, onMenu: () -> Unit, onOpenFile: () -> Unit = {}, onOpenPicture: () -> Unit = {}, under: (@Composable () -> Unit)? = null) {
    val t = CirisTheme.tokens
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if (m.first) 10.dp else 2.dp)) {
        // A long line is hard to read: on a wide window a message is a column of its own, not the window's width.
        val most: Dp = minOf(maxWidth * 0.82f, 520.dp)
        Row(Modifier.align(if (m.own) Alignment.CenterEnd else Alignment.CenterStart), verticalAlignment = Alignment.Bottom) {
            if (!m.own && m.circle != null) {
                Box(Modifier.width(CIRCLE)) { if (m.last) InitialsCircle(m.circle, m.circleName, CIRCLE) }
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = if (m.own) Alignment.End else Alignment.Start) {
                if (m.first && m.who != null) {
                    Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (m.ai) {
                            Glyph(GlyphName.AGENT, size = 13.dp, tint = t.dim)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(m.who, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = t.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        m.moderates?.let { Text(" · $it", fontSize = 12.sp, color = t.mute, maxLines = 1) }
                    }
                }
                Bubble(m, most, onMenu, onOpenFile, onOpenPicture)
                m.unsent?.let {
                    Text(it, fontSize = 12.sp, color = if (m.failed) t.danger else t.mute, fontWeight = if (m.failed) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.widthIn(max = most).padding(horizontal = 12.dp, vertical = 3.dp))
                }
                under?.invoke()
                val stamp = listOfNotNull(m.time.takeIf { m.last }, m.also).joinToString(" · ")
                if (stamp.isNotEmpty()) {
                    Text(stamp, fontSize = 11.sp, color = t.mute, modifier = Modifier.padding(horizontal = 12.dp).padding(top = 3.dp).testable("txt_chat_time.${m.id}", stamp))
                }
            }
        }
    }
}

@Composable
private fun Bubble(m: MessageLook, most: Dp, onMenu: () -> Unit, onOpenFile: () -> Unit, onOpenPicture: () -> Unit) {
    val t = CirisTheme.tokens
    val scheme = MaterialTheme.colorScheme
    // The corner on the speaker's side is drawn in where the run goes on, so a run reads as one.
    val shape = if (m.own) RoundedCornerShape(topStart = ROUND, bottomStart = ROUND, topEnd = if (m.first) ROUND else TIGHT, bottomEnd = if (m.last) ROUND else TIGHT)
    else RoundedCornerShape(topEnd = ROUND, bottomEnd = ROUND, topStart = if (m.first) ROUND else TIGHT, bottomStart = if (m.last) ROUND else TIGHT)
    val fill = when {
        m.alarm != null || m.failed -> scheme.errorContainer
        m.own -> scheme.primaryContainer
        else -> t.raised
    }
    val edge = when {
        m.alarm != null -> t.danger
        m.own || m.failed -> null
        else -> t.hairline
    }
    Column(
        Modifier.widthIn(max = most).clip(shape).background(fill)
            .then(if (edge == null) Modifier else Modifier.border(1.dp, edge, shape))
            .testableClickable("card_message_${m.id}", m.words ?: m.instead.orEmpty()) { onMenu() },
    ) {
        m.picture?.let { p -> Picture(p, "media_chat_picture.${m.id}", most, onOpenPicture) }
        if (m.alarm != null || m.answers != null || m.words != null || m.instead != null || m.file != null) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                m.alarm?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(GlyphName.WARNING, size = 16.dp, tint = t.danger)
                        Spacer(Modifier.width(6.dp))
                        Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = t.danger)
                    }
                }
                m.answers?.let { Answered(it) }
                m.words?.let { Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = t.ink) }
                m.instead?.let { Text(it, fontSize = 14.sp, lineHeight = 20.sp, fontStyle = FontStyle.Italic, color = t.dim) }
                m.file?.let { Carried(it, "btn_chat_attachment_${m.id}", onOpenFile) }
            }
        }
    }
}

/** The words this message answers, beside a line of their own. */
@Composable
private fun Answered(words: String) {
    val t = CirisTheme.tokens
    Row(Modifier.height(IntrinsicSize.Min).padding(bottom = 2.dp)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(t.hairlineStrong))
        Text(words, fontSize = 13.sp, color = t.dim, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Carried(f: FileLook, tag: String, onOpen: () -> Unit) {
    val t = CirisTheme.tokens
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.sizeIn(minHeight = 44.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(t.sunken), contentAlignment = Alignment.Center) {
            Glyph(f.glyph, size = 20.dp, tint = t.dim)
        }
        Column(Modifier.padding(horizontal = 10.dp).weight(1f, fill = false)) {
            Text(f.name, fontSize = 14.sp, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (f.size.isNotEmpty()) Text(f.size, fontSize = 12.sp, color = t.mute)
        }
        f.open?.let {
            Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 44.dp).testableClickable(tag, it) { onOpen() }, contentAlignment = Alignment.Center) {
                Text(it, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = t.brand)
            }
        }
    }
}

/** The room it takes is the picture's from the first moment; until it is there, a calm ground and one word. */
@Composable
private fun Picture(p: PictureLook, tag: String, most: Dp, onOpen: () -> Unit) {
    val t = CirisTheme.tokens
    val ratio = p.ratio.coerceIn(0.6f, 2.2f)
    val wide = minOf(most, 340.dp, 380.dp * ratio)
    Box(Modifier.width(wide).aspectRatio(ratio).background(t.sunken).testableClickable(tag, p.name) { onOpen() }, contentAlignment = Alignment.Center) {
        if (p.image != null) Image(p.image, contentDescription = p.name, contentScale = ContentScale.Crop, modifier = Modifier.width(wide).aspectRatio(ratio))
        else p.waiting?.let { Text(it, fontSize = 13.sp, color = t.dim) }
    }
}

/**
 * The field and Send. An empty field says in itself what is missing ([hint]), so nothing else has to; any other reason
 * Send is off ([off]) stands under it.
 */
@Composable
fun ChatField(draft: String, hint: String, canSend: Boolean, off: String?, onDraft: (String) -> Unit, onSend: () -> Unit, sendSays: String, attachSays: String?, onAttach: () -> Unit = {}) {
    val t = CirisTheme.tokens
    Column(Modifier.fillMaxWidth().background(t.ground).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (attachSays != null) {
                Box(Modifier.size(48.dp).testableClickable("btn_chat_attach", attachSays) { onAttach() }, contentAlignment = Alignment.Center) {
                    Glyph(GlyphName.FILE, tint = t.dim, contentDescription = attachSays)
                }
            }
            BasicTextField(
                draft, onDraft, textStyle = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = t.ink), cursorBrush = SolidColor(t.brand), maxLines = 6,
                modifier = Modifier.weight(1f).testable("input_chat_body", draft),
                decorationBox = { field ->
                    Box(Modifier.sizeIn(minHeight = 48.dp).clip(RoundedCornerShape(24.dp)).background(t.raised).border(1.dp, t.hairlineStrong, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 13.dp)) {
                        if (draft.isEmpty()) Text(hint, fontSize = 15.sp, lineHeight = 21.sp, color = t.mute, modifier = Modifier.testable("txt_chat_send_reason", hint))
                        field()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (canSend) MaterialTheme.colorScheme.primaryContainer else t.sunken)
                    .semantics { stateDescription = if (canSend) "" else off ?: hint }
                    .testableClickable("btn_chat_send", sendSays, enabled = canSend) { onSend() },
                contentAlignment = Alignment.Center,
            ) { Glyph(GlyphName.SEND, tint = if (canSend) t.ink else t.mute, contentDescription = sendSays) }
        }
        if (off != null) Text(off, fontSize = 12.sp, color = t.dim, modifier = Modifier.padding(start = 16.dp, top = 4.dp).testable("txt_chat_send_reason", off))
    }
}
