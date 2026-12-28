package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.ui.theme.InstrumentTokens
import ai.ciris.mobile.shared.viewmodels.ChatPictures
import ai.ciris.mobile.shared.viewmodels.PictureSaved
import ai.ciris.mobile.shared.viewmodels.PictureStand
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.primitives.pathInWords
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** One of the chat's pictures: its row, and what it is called. */
data class ViewedPhoto(val id: String, val name: String)

/** A photo is looked at on the dark ground whatever the page is in: nothing beside it is brighter than it. */
private val STAGE = InstrumentTokens

/** How much larger a photo can be made. */
internal const val MOST_ZOOM = 4f

/** How large [photo] stands in [box] at its own size, all of it to be seen. */
internal fun fitted(photo: Size, box: Size): Size {
    if (photo.width <= 0f || photo.height <= 0f) return Size.Zero
    val s = minOf(box.width / photo.width, box.height / photo.height)
    return Size(photo.width * s, photo.height * s)
}

/** [to], but never so far that an edge of the photo, [zoom] times as large as [fit], comes into the [box] from outside. */
internal fun within(to: Offset, zoom: Float, fit: Size, box: Size): Offset {
    val x = ((fit.width * zoom - box.width) / 2).coerceAtLeast(0f)
    val y = ((fit.height * zoom - box.height) / 2).coerceAtLeast(0f)
    return Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y, y))
}

/** Where the photo stands after it became [zoom] instead of [was] times as large about [point] (from the middle): what was under the fingers stays there. */
internal fun about(point: Offset, at: Offset, was: Float, zoom: Float): Offset = point - (point - at) * (zoom / was)

/**
 * The chat's photos whole, one after the other (CSD-091 section 2.6): a swipe goes on, two fingers or a double tap make one larger.
 * What is drawn is the node's safe copy; Save writes the file as it was sent. The caller closes it when [open] is a photo of the chat no more.
 */
@Composable
fun ChatPhotoViewer(pictures: ChatPictures, photos: List<ViewedPhoto>, open: String, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val now by rememberUpdatedState(photos)
    val pager = rememberPagerState(initialPage = photos.indexOfFirst { it.id == open }.coerceAtLeast(0)) { now.size }
    val scope = rememberCoroutineScope()
    // The page follows the photo, not its number: one that is taken back before it moves the others up.
    LaunchedEffect(photos) { photos.indexOfFirst { it.id == open }.let { if (it >= 0 && it != pager.currentPage) pager.scrollToPage(it) } }
    LaunchedEffect(pager.settledPage) { now.getOrNull(pager.settledPage)?.let { onOpen(it.id) } }
    var zoomed by remember { mutableStateOf(false) }
    val at = photos.getOrNull(pager.currentPage) ?: return
    fun go(by: Int) { val to = pager.currentPage + by; if (to in now.indices) scope.launch { zoomed = false; pager.animateScrollToPage(to) } }
    var saved by remember(at.id) { mutableStateOf<PictureSaved?>(null) }
    var saving by remember(at.id) { mutableStateOf(false) }
    val save = { if (!saving) { saving = true; saved = null; scope.launch { saved = pictures.save(at.id, at.name); saving = false } }; Unit }
    val focus = remember { FocusRequester() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(STAGE.ground).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                val step = when (e.key) { Key.DirectionRight -> if (rtl) -1 else 1; Key.DirectionLeft -> if (rtl) 1 else -1; else -> 0 }
                if (step == 0 || e.type != KeyEventType.KeyDown) false else { go(step); true }
            }.testable("sheet_chat_picture", at.name).windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            LaunchedEffect(Unit) { focus.requestFocus() }
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(at.name, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = STAGE.ink)
                    if (photos.size > 1) {
                        val which = localizedString("mobile.step_position", mapOf("n" to (pager.currentPage + 1).toString(), "total" to photos.size.toString()))
                        Text(which, fontSize = 12.sp, lineHeight = 16.sp, color = STAGE.dim, modifier = Modifier.testable("txt_chat_picture_position", which))
                    }
                }
                TextButton(onClick = save, enabled = !saving, modifier = Modifier.testableClickable("btn_chat_picture_save", enabled = !saving) { save() }) {
                    Text(localizedString("mobile.files_save_copy"), color = if (saving) STAGE.dim else STAGE.ink)
                }
                TextButton(onClick = onClose, modifier = Modifier.testableClickable("btn_chat_picture_close") { onClose() }) { Text(localizedString("common_close"), color = STAGE.ink) }
            }
            when (val s = saved) {
                // The file itself may still have to come from another device: that takes up to twenty seconds.
                null -> if (saving) localizedString("mobile.state_loading") else null
                is PictureSaved.To -> localizedString("mobile.files_saved_to", "path", pathInWords(s.path)) + if (s.pictureOnly) " " + localizedString("mobile.files_save_picture_only") else ""
                PictureSaved.Failed -> localizedString("mobile.files_save_failed")
            }?.let {
                Text(it, fontSize = 13.sp, lineHeight = 18.sp, color = STAGE.ink, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp).testable("txt_chat_picture_saved", it))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { photos.getOrNull(it)?.id ?: it }) { n ->
                    photos.getOrNull(n)?.let { p -> OnePhoto(pictures, p, inSight = n == pager.currentPage, onZoom = { zoomed = it }) }
                }
                // With a pointer nobody swipes.
                if (photos.size > 1 && (getPlatform() == Platform.DESKTOP || getPlatform() == Platform.WEB)) {
                    if (pager.currentPage > 0) Beside("btn_chat_picture_before", localizedString("mobile.chat_photo_before"), Alignment.CenterStart, back = true) { go(-1) }
                    if (pager.currentPage < photos.lastIndex) Beside("btn_chat_picture_next", localizedString("mobile.chat_photo_next"), Alignment.CenterEnd, back = false) { go(1) }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.Beside(tag: String, says: String, where: Alignment, back: Boolean, onPress: () -> Unit) {
    Box(
        Modifier.align(where).padding(12.dp).size(48.dp).clip(CircleShape).background(STAGE.ground.copy(alpha = 0.6f)).testableClickable(tag, says) { onPress() },
        contentAlignment = Alignment.Center,
    ) { Glyph(GlyphName.ARROW_FORWARD, Modifier.scale(if (back) -1f else 1f, 1f), size = 24.dp, tint = STAGE.ink, contentDescription = says) }
}

/** One photo: the chat's own copy at once, the large one when it is here. It can be made larger only while it is [inSight]. */
@Composable
private fun OnePhoto(pictures: ChatPictures, photo: ViewedPhoto, inSight: Boolean, onZoom: (Boolean) -> Unit) {
    val small = (pictures.stands.readOr(emptyMap())[photo.id] as? PictureStand.Here)?.image
    var large by remember(photo.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(photo.id) { large = pictures.whole(photo.id) }
    var zoom by remember(photo.id) { mutableStateOf(1f) }
    var at by remember(photo.id) { mutableStateOf(Offset.Zero) }
    LaunchedEffect(inSight) { if (!inSight) { zoom = 1f; at = Offset.Zero } }
    LaunchedEffect(inSight, zoom > 1f) { if (inSight) onZoom(zoom > 1f) }
    val shown = large ?: small
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val box = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val fit = shown?.let { fitted(Size(it.width.toFloat(), it.height.toFloat()), box) } ?: Size.Zero
        fun to(z: Float, about: Offset, pan: Offset = Offset.Zero) {
            val next = z.coerceIn(1f, MOST_ZOOM)
            at = within(about(about, at, zoom, next) + pan, next, fit, box)
            zoom = next
        }
        if (shown == null) Text(localizedString("mobile.state_loading"), color = STAGE.dim)
        else Image(
            shown, contentDescription = photo.name, contentScale = ContentScale.Fit, filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize()
                .testable("media_chat_picture_whole.${photo.id}", photo.name)
                .pointerInput(photo.id, fit) {
                    detectTapGestures(onDoubleTap = { p -> to(if (zoom > 1f) 1f else 2.5f, p - Offset(box.width / 2, box.height / 2)) })
                }
                .pointerInput(photo.id, fit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val e = awaitPointerEvent()
                            // One finger on a photo at its own size is the pager's.
                            if (e.changes.count { it.pressed } > 1 || zoom > 1f) {
                                val z = e.calculateZoom()
                                val c = e.calculateCentroid(useCurrent = false)
                                if (c != Offset.Unspecified) to(zoom * z, c - Offset(box.width / 2, box.height / 2), e.calculatePan())
                                e.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (e.changes.any { it.pressed })
                    }
                }
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = at.x; translationY = at.y },
        )
    }
}
