package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.drive.PhotoNotes
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.reasonSentence
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.ChosenPhoto
import ai.ciris.mobile.shared.viewmodels.PhotosToSend
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.primitives.oneAfterTheOther
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The photos chosen for this chat, over the field, before they go (CSD-091 section 2.6): each with its own way out, what they say of
 * themselves in words, and then one button to send them, or two of the same weight where they say something.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatPhotosStrip(toSend: PhotosToSend, open: Boolean) {
    val photos by toSend.photos.collectAsState()
    val reading by toSend.reading.collectAsState()
    val unread by toSend.unread.collectAsState()
    if (photos.isEmpty() && reading == 0 && unread == 0) return
    val t = CirisTheme.tokens
    val waiting = photos.filter { it.state == ChosenPhoto.State.Chosen }
    val notes = photos.fold(PhotoNotes()) { n, p -> n + p.notes }
    val busy = photos.any { it.state == ChosenPhoto.State.Sending }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).testable("card_chat_photos", photos.size.toString()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (photos.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.forEach { p -> Chosen(p, toSend) }
        }
        if (reading > 0) Line(localizedString("mobile.chat_photo_reading"), "txt_chat_photos_reading")
        if (unread > 0) Line(localizedString("mobile.chat_photo_unread", "n", unread.toString()), "txt_chat_photos_unread")
        if (photos.any { it.smallerTo != null }) Line(localizedString("mobile.chat_photo_smaller"), "txt_chat_photos_smaller")
        photos.forEach { p ->
            when (val s = p.state) {
                is ChosenPhoto.State.NotSent -> Line(localizedString("mobile.chat_not_sent") + (s.reason?.let { ": " + if (it.startsWith("mobile.")) localizedString(it) else reasonSentence(it) }.orEmpty()), "txt_chat_photo_not_sent.${p.key}", wrong = true)
                ChosenPhoto.State.NotKnown -> Line(localizedString("mobile.chat_photo_not_known"), "txt_chat_photo_not_sent.${p.key}", wrong = true)
                else -> Unit
            }
        }
        if (notes.any) {
            val what = listOfNotNull(
                localizedString("mobile.chat_photo_place").takeIf { notes.place }, localizedString("mobile.chat_photo_time").takeIf { notes.time },
                localizedString("mobile.chat_photo_camera").takeIf { notes.camera }, localizedString("mobile.chat_photo_name").takeIf { notes.name },
            ).let { oneAfterTheOther(it) }
            Line(localizedString(if (photos.size == 1) "mobile.chat_photo_says_one" else "mobile.chat_photo_says", "what", what), "txt_chat_photos_say", loud = true)
        }
        if (waiting.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val may = open && !busy && reading == 0
            if (notes.any) {
                Send("btn_chat_photo_without", localizedString("mobile.chat_photo_without"), may) { toSend.send(bare = true) }
                Send("btn_chat_photo_with", localizedString("mobile.chat_photo_with"), may) { toSend.send(bare = false) }
            } else Send("btn_chat_photo_send", localizedString("mobile.chat_send"), may) { toSend.send(bare = false) }
        }
    }
}

@Composable
private fun Chosen(p: ChosenPhoto, toSend: PhotosToSend) {
    val t = CirisTheme.tokens
    val shape = RoundedCornerShape(12.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(shape).background(t.sunken).testable("media_chat_chosen.${p.key}", p.name)) {
            if (p.small != null) Image(p.small, contentDescription = p.name, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            else Glyph(GlyphName.PHOTO, Modifier.align(Alignment.Center), size = 32.dp, tint = t.dim)
            if (p.state == ChosenPhoto.State.Sending) {
                val says = localizedString("mobile.chat_sending")
                Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(8.dp)).background(t.raised).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(says, fontSize = 11.sp, lineHeight = 14.sp, color = t.dim, modifier = Modifier.testable("txt_chat_photo_sending.${p.key}", says))
                }
            } else {
                val remove = localizedString("mobile.common_remove")
                Box(Modifier.align(Alignment.TopEnd).size(44.dp).testableClickable("btn_chat_photo_remove.${p.key}", remove) { toSend.remove(p.key) }, contentAlignment = Alignment.TopEnd) {
                    Box(Modifier.padding(6.dp).size(24.dp).clip(CircleShape).background(t.raised), contentAlignment = Alignment.Center) { Glyph(GlyphName.XMARK, size = 14.dp, tint = t.ink, contentDescription = remove) }
                }
            }
        }
        if (p.state is ChosenPhoto.State.NotSent || p.state == ChosenPhoto.State.NotKnown) {
            // It is one of the chosen again, and goes with the button that says how.
            val again = localizedString("mobile.common_try_again")
            Box(Modifier.sizeIn(minHeight = 44.dp).testableClickable("btn_chat_photo_again.${p.key}", again) { toSend.backToChosen(p.key) }, contentAlignment = Alignment.Center) {
                Text(again, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = t.brand)
            }
        }
    }
}

@Composable
private fun Line(says: String, tag: String, wrong: Boolean = false, loud: Boolean = false) {
    val t = CirisTheme.tokens
    Text(says, fontSize = 13.sp, lineHeight = 18.sp, color = if (wrong) t.danger else if (loud) t.ink else t.dim, modifier = Modifier.testable(tag, says))
}

/** Both of two such buttons look the same: neither is the one the app would have. */
@Composable
private fun Send(tag: String, says: String, may: Boolean, onSend: () -> Unit) {
    val t = CirisTheme.tokens
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.sizeIn(minHeight = 44.dp).clip(shape).background(t.raised).border(1.dp, t.hairlineStrong, shape).testableClickable(tag, says, enabled = may) { onSend() }.padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(says, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = if (may) t.ink else t.mute) }
}
