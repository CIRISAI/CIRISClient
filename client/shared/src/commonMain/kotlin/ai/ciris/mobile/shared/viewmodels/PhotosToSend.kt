package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.PhotoData
import ai.ciris.mobile.shared.models.drive.PhotoNotes
import ai.ciris.mobile.shared.models.drive.RenderTier
import ai.ciris.mobile.shared.platform.PickedPhoto
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.ownPhotoAsJpeg
import ai.ciris.mobile.shared.platform.ownPhotoSmall
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The most photos chosen at once. */
const val PHOTOS_AT_ONCE = 10

/** What the node makes a copy of: at most this many pixels and bytes, and no side longer than this (CIRISServer `src/media_render.rs`). */
internal const val NODE_PIXELS = 33_000_000L
internal const val NODE_SIDE = 16_384L
internal const val NODE_BYTES = 16_000_000L

/** What a photo larger than that is made into, with room to spare. */
internal const val SMALLER_PIXELS = 24_000_000L
internal const val SMALLER_BYTES = 12_000_000L

/** One photo over the field, before it is sent. */
class ChosenPhoto(
    val key: Int, val name: String, val type: String, val bytes: ByteArray, val small: ImageBitmap?, val notes: PhotoNotes,
    /** It was larger than a node takes, and was made smaller: to so many megapixels. */
    val smallerTo: Int? = null, val state: State = State.Chosen,
) {
    sealed interface State {
        data object Chosen : State
        data object Sending : State
        /** Nothing was sent, and why: a key of the bundle, or the node's own id. */
        data class NotSent(val reason: String?) : State
        /** No answer: it may be in the chat. Never sent again by itself. */
        data object NotKnown : State
    }
    internal fun now(s: State) = ChosenPhoto(key, name, type, bytes, small, notes, smallerTo, s)
}

/** How a photo is made ready: what [bytes] become, as what, and how far smaller. Null: this device can't read it. */
internal class ReadyPhoto(val bytes: ByteArray, val type: String, val smallerTo: Int?)

/**
 * A photo as it goes: unchanged where the node can make a copy of it, else a JPEG of it with everything it says of itself. A HEIC
 * always, and one of more pixels or bytes than a node takes (CSD-091 section 2.6).
 */
internal suspend fun readyPhoto(bytes: ByteArray, asJpeg: suspend (ByteArray, Long, Int) -> ByteArray?): ReadyPhoto? {
    val type = RenderTier.typeToDeclare(bytes)
    val sides = PhotoData.sides(bytes)
    val pixels = sides?.let { (w, h) -> w * h }
    val long = sides?.let { (w, h) -> maxOf(w, h) } ?: 0
    val large = bytes.size > NODE_BYTES || (pixels ?: 0) > NODE_PIXELS || long > NODE_SIDE
    // A wide panorama has few pixels and one side that is too long: it is made smaller by that.
    val bySide = if (long > NODE_SIDE) (pixels!! * (NODE_SIDE - 384.0) / long * (NODE_SIDE - 384.0) / long).toLong() else Long.MAX_VALUE
    if (type in listOf("image/jpeg", "image/png", "image/webp", "image/gif") && !large && pixels != null) return ReadyPhoto(bytes, type, null)
    if (!type.startsWith("image/")) return null
    // A HEIC of a size the node takes keeps it. Only where that JPEG has too many bytes, or the photo is too large, it is made smaller.
    val whole = if (large) emptyList() else listOf(Triple(NODE_PIXELS, 92, NODE_BYTES))
    for ((pixelsAtMost, quality, bytesAtMost) in whole + listOf(Triple(SMALLER_PIXELS, 92, SMALLER_BYTES), Triple(SMALLER_PIXELS, 82, SMALLER_BYTES), Triple(SMALLER_PIXELS / 2, 82, SMALLER_BYTES))) {
        val most = minOf(pixelsAtMost, bySide)
        val made = asJpeg(bytes, most, quality) ?: return null
        val (w, h) = PhotoData.sides(made) ?: return null
        val now = w * h
        if (made.size > bytesAtMost || now > NODE_PIXELS || maxOf(w, h) > NODE_SIDE) continue
        // Said only where it has fewer: a HEIC that became a JPEG of its own size isn't smaller. Of an unknown size, one that just fits was cut to fit.
        val smaller = if (pixels != null) now < pixels * 98 / 100 else now >= most * 95 / 100
        return ReadyPhoto(made, "image/jpeg", ((now + 500_000) / 1_000_000).toInt().coerceAtLeast(1).takeIf { smaller })
    }
    return null
}

/** The photos chosen for one chat, until each is in it. [write] puts one into the room; [sent] has the room read again. */
class PhotosToSend(
    private val scope: CoroutineScope,
    private val write: suspend (name: String, type: String, bytes: ByteArray) -> Unit,
    private val sent: () -> Unit,
    private val asJpeg: suspend (ByteArray, Long, Int) -> ByteArray? = ::ownPhotoAsJpeg,
    private val small: suspend (ByteArray, Int) -> ImageBitmap? = ::ownPhotoSmall,
) {
    private val _photos = MutableStateFlow<List<ChosenPhoto>>(emptyList())
    val photos: StateFlow<List<ChosenPhoto>> = _photos.asStateFlow()

    private val _reading = MutableStateFlow(0)
    /** How many were picked and are still being made ready. */
    val reading: StateFlow<Int> = _reading.asStateFlow()

    private val _unread = MutableStateFlow(0)
    /** How many of the last pick this device couldn't read. */
    val unread: StateFlow<Int> = _unread.asStateFlow()

    private var last = 0
    private var going = false

    fun choose(picked: List<PickedPhoto>, unread: Int) {
        if (picked.isEmpty() && unread == 0) return
        val room = (PHOTOS_AT_ONCE - _photos.value.size - _reading.value).coerceAtLeast(0)
        val take = picked.take(room)
        _unread.value = unread
        _reading.value += take.size
        scope.launch {
            for (p in take) {
                val made = try {
                    withContext(Dispatchers.Default) {
                        readyPhoto(p.bytes, asJpeg)?.let { r ->
                            // Whatever isn't known to say nothing is told as if it said it.
                            val notes = PhotoData.notes(r.bytes) ?: if (r.type == "image/gif") PhotoNotes() else PhotoNotes(true, true, true, true)
                            ChosenPhoto(++last, named(p.name, r.type), r.type, r.bytes, small(r.bytes, 360), notes, r.smallerTo)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) { // a library that isn't there, or no memory, costs this photo and not the app
                    PlatformLogger.w("PhotosToSend", "a photo could not be read: ${errorForLog(e)}")
                    null
                }
                _reading.value -= 1
                if (made == null) _unread.value += 1 else _photos.update { it + made }
            }
        }
    }

    fun remove(key: Int) {
        _photos.update { all -> all.filterNot { it.key == key && it.state != ChosenPhoto.State.Sending } }
        if (_photos.value.isEmpty()) _unread.value = 0
    }

    /**
     * Send them, one after another in their order. [bare]: without what they say of themselves, and under a name that says nothing
     * either (a camera's own names hold the day). One that can't be made so for certain isn't sent. One that isn't taken stays, with
     * its reason, and the others go on. One of which nobody knows whether it came isn't sent by this: its own Try again puts it back among them ([backToChosen]).
     */
    fun send(bare: Boolean) = go(_photos.value.filter { it.state == ChosenPhoto.State.Chosen }.map { it.key }, bare)

    /** Try again on one that wasn't taken, or may not have come: it waits for the person's press on how to send it. */
    fun backToChosen(key: Int) { if (_photos.value.any { it.key == key && it.state != ChosenPhoto.State.Sending }) set(key, ChosenPhoto.State.Chosen) }

    private fun go(keys: List<Int>, bare: Boolean) {
        if (going) return
        going = true
        scope.launch {
            try {
                for (key in keys) {
                    val p = _photos.value.firstOrNull { it.key == key } ?: continue
                    val bytes = if (!bare || !p.notes.any) p.bytes else withContext(Dispatchers.Default) { PhotoData.without(p.bytes) }
                    if (bytes == null) { set(key, ChosenPhoto.State.NotSent(NOT_CERTAIN)); continue }
                    set(key, ChosenPhoto.State.Sending)
                    val became: ChosenPhoto.State? = try {
                        write(if (bare) "photo." + p.name.substringAfterLast('.', "jpg") else p.name, p.type, bytes)
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: NodeRefusal) {
                        if (e.isNoAnswer()) ChosenPhoto.State.NotKnown else ChosenPhoto.State.NotSent(e.reasonId)
                    } catch (e: Exception) {
                        PlatformLogger.w("PhotosToSend", "no answer: ${errorForLog(e)}")
                        ChosenPhoto.State.NotKnown
                    }
                    if (became == null) _photos.update { all -> all.filterNot { it.key == key } } else set(key, became)
                    sent()
                }
            } finally {
                going = false
            }
        }
    }

    private fun set(key: Int, s: ChosenPhoto.State) = _photos.update { all -> all.map { if (it.key == key) it.now(s) else it } }

    /** Its own name, with the ending of what it is now. */
    private fun named(name: String, type: String): String {
        val end = when (type) { "image/png" -> "png"; "image/webp" -> "webp"; "image/gif" -> "gif"; else -> "jpg" }
        val stem = name.substringBeforeLast('.').ifBlank { "photo" }
        val had = name.substringAfterLast('.', "").lowercase()
        return if (had == end || end == "jpg" && had == "jpeg") name else "$stem.$end"
    }

    companion object {
        /** A key of the bundle: it couldn't be made without what it says of itself. */
        const val NOT_CERTAIN = "mobile.chat_photo_not_certain"
    }
}
