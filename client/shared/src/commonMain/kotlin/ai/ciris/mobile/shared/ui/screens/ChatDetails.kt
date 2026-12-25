package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.momentTime
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.unopenedText
import ai.ciris.mobile.shared.platform.copyToClipboard
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.ChatPictures
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.datetime.Instant

/** What proves a message, and everything of it that nobody needs to read it (CSD-091 section 2.5). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetails(message: CegChatMessage, names: RoomNames, onClose: () -> Unit) {
    val t = CirisTheme.tokens
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.raised, contentColor = t.ink, shape = CirisShape.sheet, tonalElevation = 0.dp, dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().testable("sheet_chat_details")) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(localizedString("mobile.call_path_details"), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose, modifier = Modifier.testableClickable("btn_chat_details_close") { onClose() }) { Text(localizedString("common_close"), color = t.brand) }
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().testableVerticalScroll(name = "txt_chat_details").padding(horizontal = 18.dp).padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val signer = names.resolve(message.speakerKeyId, message.authorPerson, message.mine, message.authorName)
                val who = if (message.mine) localizedString("mobile.chat_you") else signer.name ?: localizedString("mobile.chat_sender_unnamed", "key", signer.shortKey)
                val at = runCatching { Instant.parse(message.assertedAt.trim()) }.getOrNull()?.let { "${formatDate(it)} ${momentTime(it)}" } ?: message.assertedAt
                val locked = unopenedText(message)
                val lockedSays = locked?.sentence { k, p -> localizedString(k, p) }
                val broken = locked?.key == SEAL_BROKEN
                // An edited message comes with the time of its last edit, and none of when it was first sent.
                Fact(localizedString(if (message.wasEdited) "mobile.chat_edited" else "mobile.chat_sent"), at, "txt_chat_details_time")
                // What is wrong with it, where the device said so. That it is right is not said: the device doesn't say it.
                Fact(localizedString("mobile.data_receipt_signed_by"), who, "txt_provenance_message_${message.attestationId}", wrong = lockedSays.takeIf { broken })
                if (names.isPrivate == true) Fact(localizedString("mobile.chat_encrypted_for"), localizedString("mobile.chat_encrypted_members"), "txt_chat_details_encrypted")
                message.file?.mime?.takeIf { it.isNotBlank() }?.let { Fact(localizedString("mobile.memory_label_type"), it, "txt_chat_details_type") }
                val status = when (message.status) {
                    CegChatMessage.STATUS_WITHDRAWN -> localizedString("mobile.accord_badge_withdrawn")
                    CegChatMessage.STATUS_SUPERSEDED -> localizedString("mobile.accord_badge_superseded")
                    CegChatMessage.STATUS_RECANTED -> localizedString("mobile.accord_badge_recanted")
                    else -> lockedSays.takeIf { !broken }
                }
                status?.let { Fact(localizedString("mobile.files_details_status"), it, "txt_chat_details_status") }

                HorizontalDivider(Modifier.padding(top = 6.dp), color = t.hairline)
                Text(localizedString("mobile.chat_for_support"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = t.dim)
                // The ids themselves, for anyone verifying (CIRISClient#373), and what this device's own store said of one that did not open.
                Id(localizedString("mobile.memory_label_id"), message.attestationId, "id")
                Id(localizedString("mobile.data_receipt_key_label"), message.speakerKeyId, "author")
                message.attestingKeyId.takeIf { it.isNotBlank() && it != message.speakerKeyId }?.let { Id(localizedString("mobile.source_device"), it, "device") }
                message.statusAttestationId?.let { Text(localizedString("mobile.chat_details_composer", "id", it), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = t.dim) }
                if (message.subjectKeyIds.isNotEmpty()) {
                    Text(
                        localizedString("mobile.chat_details_subjects", "ids", message.subjectKeyIds.joinToString(", ") { ai.ciris.mobile.shared.ceg.personName(it) }),
                        fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = t.dim,
                    )
                }
                locked?.detail?.let { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = t.dim) }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, tag: String, wrong: String? = null) {
    if (value.isBlank()) return
    val t = CirisTheme.tokens
    Column(Modifier.testable(tag, listOfNotNull("$label $value", wrong).joinToString(" "))) {
        Text(label, fontSize = 12.sp, color = t.dim)
        Text(value, fontSize = 15.sp, color = t.ink)
        wrong?.let { Text(it, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = t.danger) }
    }
}

@Composable
private fun Id(label: String, value: String, tag: String) {
    if (value.isBlank()) return
    val t = CirisTheme.tokens
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = t.dim)
            Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = t.ink)
        }
        TextButton(onClick = { copyToClipboard(value) }, modifier = Modifier.testableClickable("btn_chat_details_copy_$tag") { copyToClipboard(value) }) {
            Text(localizedString("mobile.common_copy"), color = t.brand)
        }
    }
}

/** A picture's safe copy, whole. Where it doesn't come, the page closes by itself: the message still has its small one. */
@Composable
fun ChatWholePicture(pictures: ChatPictures, id: String, name: String, onClose: () -> Unit) {
    val t = CirisTheme.tokens
    var image by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(id) { image = pictures.whole(id); if (image == null) onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(t.ground).testable("sheet_chat_picture", name)) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 14.sp, maxLines = 1, color = t.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose, modifier = Modifier.testableClickable("btn_chat_picture_close") { onClose() }) { Text(localizedString("common_close"), color = t.brand) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                val here = image
                if (here == null) Text(localizedString("mobile.state_loading"), color = t.dim)
                else Image(here, contentDescription = name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
