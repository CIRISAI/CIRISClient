package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.orNone
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.DigestCheck
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.ByteState
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.drive.PictureInfo
import ai.ciris.mobile.shared.models.drive.RenderTier
import ai.ciris.mobile.shared.platform.util.Sha256
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** The safe copy's bytes, and the digest the node sent with them. */
class PictureBytes(val bytes: ByteArray, val sha256: String?)

/** 409: its bytes are not on this device yet, and how much is there where the node says so. [nobody]: no device that has it could be asked. */
class PictureOnItsWay(val received: Long?, val size: Long?, val nobody: Boolean = false) : Exception("on its way")

/**
 * The safe copies of pictures, made by the person's own node (CSD-091 §2.5, §2.6, CIRISServer#1004). The client never
 * decodes the file as it was sent (CC 5.3.2.12). [original] is asked for to be saved, and for nothing else.
 */
interface PictureSource {
    /** `renditions` of the node's media policy: nothing is asked for where it isn't true. */
    suspend fun served(): Boolean
    /** Whether the node names [PICTURE_CHAT] among its sizes. Asked after [served]; one that isn't named is refused with a 400. */
    suspend fun hasChatSize(): Boolean = false
    suspend fun info(room: String, id: String): PictureInfo
    suspend fun copy(room: String, id: String, size: String): PictureBytes
    suspend fun original(room: String, id: String): OpenedFile = throw UnsupportedOperationException("original")
}

/** Where a picture stands. Null, and [None], draw the file's row. */
sealed interface PictureStand {
    /** It is on its way. [ratio] is null until its size is known. */
    data class Coming(
        val ratio: Float?, val soft: ImageBitmap? = null, val received: Long? = null, val size: Long? = null,
        /** Nobody it could come from is there now. */
        val nobodyHere: Boolean = false,
    ) : PictureStand
    data class Here(val ratio: Float, val image: ImageBitmap) : PictureStand
    /** No picture can be made of it, or there is no such file: never asked for again. */
    data object None : PictureStand
}

/** The pictures of a room by its id, for the pages that show a room's files. Null where a page is drawn without them. */
val LocalPictures = androidx.compose.runtime.staticCompositionLocalOf<((String) -> ChatPictures)?> { null }

/** What came of saving the original. */
sealed interface PictureSaved {
    data class To(val path: String, val pictureOnly: Boolean = false) : PictureSaved
    data object Failed : PictureSaved
}

/** 320 px on its long edge. The chat draws larger than that, and doesn't ask for it. */
const val PICTURE_THUMB = "thumb"
const val PICTURE_WHOLE = "display"
/** At most 1,080 px on its long edge: the size a chat draws. */
const val PICTURE_CHAT = "chat"

/** What the node may send as a safe copy: 2048 px on the long edge fit well inside it. */
private const val MAX_COPY_BYTES = 16 * 1024 * 1024

/** When to ask again while it is on its way, and while nobody has it or no answer came, in milliseconds; the last one goes on. */
internal val ON_ITS_WAY_AGAIN = longArrayOf(1_000, 1_000, 2_000, 2_000, 4_000, 8_000, 15_000, 30_000)
internal val NOBODY_AGAIN = longArrayOf(60_000, 120_000, 300_000, 600_000)

/** A file of the room that is drawn as a picture where the node makes copies: one that opened here, is live and isn't held. */
val DriveEntry.isPhoto: Boolean
    get() = byteState == ByteState.HERE && mediaType?.startsWith("image/") == true && !ai.ciris.mobile.shared.models.chat.isHeld(unopenedReason, moderation)

/** The pictures of the chat that is open. One [ChatPictures] for each room; it keeps no more than [keep] of them, in memory alone. */
@OptIn(ExperimentalEncodingApi::class)
class ChatPictures(
    private val room: String,
    private val source: PictureSource,
    private val decode: (ByteArray) -> ImageBitmap,
    private val keep: Int = 24,
    /** In place of the clock, for a test. */
    private val pause: (suspend (Long) -> Unit)? = null,
    private val write: (name: String, type: String, bytes: ByteArray) -> String? = { n, t, b -> ai.ciris.mobile.shared.platform.saveFileCopy(n, t, b) },
) {
    private val _stands = MutableStateFlow<Map<String, PictureStand>>(emptyMap())
    val stands: StateFlow<Map<String, PictureStand>> = _stands.asStateFlow()

    private val _served = MutableStateFlow<Boolean?>(null)
    /** Whether the node makes copies; null until it said so. A photo has its place only where this is true. */
    val served: StateFlow<Boolean?> = _served.asStateFlow()
    private var chatSize = false
    private val servedLock = Mutex()

    /**
     * The longest edge a picture is drawn with, in pixels of this screen. The node's small copy is too coarse for a phone. Where it
     * has no [PICTURE_CHAT], its large one, several times what is drawn, is made smaller here before it is kept.
     */
    var edge: Int = 1_080
        set(px) { field = px.coerceIn(480, 1_200) }

    /** Those a row is asking for now, so that two rows never ask for one picture. */
    private val inHand = mutableSetOf<String>()
    private val inHandLock = Mutex()

    /** Four at a time. The node makes two copies at once; one it has to fetch first must not hold up those that are here. */
    private val hands = Semaphore(4)

    /** Ask the node once whether it makes copies. */
    suspend fun ask() { isServed() }

    /**
     * Bring the picture [id] and stay with it until it is here or there will be none; the row that asks cancels this when it
     * leaves the page. What the node answers decides by its status alone (CSD-091 §2.6). [known]: its size from the row.
     */
    suspend fun bring(id: String, mime: String?, known: PictureInfo? = null) {
        if (mime?.startsWith("image/") != true || !isServed()) return
        val stand = _stands.value[id]
        if (stand is PictureStand.Here || stand == PictureStand.None) return
        if (!inHandLock.withLock { inHand.add(id) }) return
        try {
            if (stand == null) known?.let { comes(id, it) }
            stay(id)
        } finally {
            // Also where the page was left: the next one asks again.
            withContext(kotlinx.coroutines.NonCancellable) { inHandLock.withLock { inHand.remove(id) } }
        }
    }

    private suspend fun stay(id: String) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        var coming = 0
        var nobody = 0
        while (true) {
            val wait = try {
                val ratio = (_stands.value[id] as? PictureStand.Coming)?.ratio ?: run {
                    val info = hands.withPermit { source.info(room, id) }
                    info.ratio ?: return none(id)
                    comes(id, info)
                    info.ratio!!
                }
                val image = hands.withPermit { image(id, if (chatSize) PICTURE_CHAT else PICTURE_WHOLE, edge) } ?: return none(id)
                _stands.update { all -> (all - id + (id to PictureStand.Here(ratio, image))).entries.toList().takeLast(keep).associate { it.key to it.value } }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: PictureOnItsWay) {
                waits(id) { it.copy(received = e.received, size = e.size, nobodyHere = e.nobody) }
                if (e.nobody) { coming = 0; NOBODY_AGAIN[minOf(nobody++, NOBODY_AGAIN.lastIndex)] }
                else { nobody = 0; ON_ITS_WAY_AGAIN[minOf(coming++, ON_ITS_WAY_AGAIN.lastIndex)] }
            } catch (e: NodeRefusal) {
                when {
                    // Taken back (410) or held (403): gone now, before the room's list says so. One that is let go again is
                    // asked for anew, because [only] has dropped it meanwhile.
                    e.statusCode in listOf(400, 403, 410, 413, 415, 422) || e.statusCode == 404 && e.reasonId != NOBODY_HAS_IT -> return none(id)
                    else -> {
                        if (e.statusCode == 404) waits(id) { it.copy(received = null, size = null, nobodyHere = true) }
                        coming = 0
                        NOBODY_AGAIN[minOf(nobody++, NOBODY_AGAIN.lastIndex)]
                    }
                }
            } catch (e: Exception) {
                NOBODY_AGAIN[minOf(nobody++, NOBODY_AGAIN.lastIndex)]
            } catch (e: Throwable) {
                // Not an answer that didn't come: something the app is built with is missing, or there is no memory for it. The file's line stands.
                PlatformLogger.w(TAG, "a picture costs an error: ${errorForLog(e)}")
                return none(id)
            }
            if (pause != null) pause.invoke(wait) else pace.pause(wait)
        }
    }

    /** Only [ids] are pictures of this chat now: what was taken back, is held or is behind a block is forgotten at once. */
    fun only(ids: Set<String>) = _stands.update { all -> if (all.keys.all { it in ids }) all else all.filterKeys { it in ids } }

    private fun none(id: String) = _stands.update { it + (id to PictureStand.None) }

    private fun comes(id: String, info: PictureInfo) {
        val ratio = info.ratio ?: return
        val soft = info.placeholder?.let { h -> orNone(TAG, "a picture's first colours") { thumbhashColours(Base64.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(h))?.toImage() } }
        waits(id) { it.copy(ratio = ratio, soft = soft ?: it.soft) }
    }

    private fun waits(id: String, now: (PictureStand.Coming) -> PictureStand.Coming) =
        _stands.update { all -> all + (id to now(all[id] as? PictureStand.Coming ?: PictureStand.Coming(null))) }

    /** The whole picture, for a press on it; null where it didn't come. */
    suspend fun whole(id: String): ImageBitmap? = try {
        if (isServed()) image(id, PICTURE_WHOLE) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    } catch (e: Throwable) {
        PlatformLogger.w(TAG, "a whole picture costs an error: ${errorForLog(e)}")
        null
    }

    /**
     * Save the file [id] as it was sent, checked against its digest and by the rule Files saves by. It is written, and no
     * decoder is given it.
     */
    suspend fun save(id: String, name: String): PictureSaved = try {
        val file = source.original(room, id)
        withContext(Dispatchers.Default) {
            val bytes = Base64.decode(file.bytesBase64)
            if (DigestCheck.of(file, bytes) !is DigestCheck.Verified) return@withContext PictureSaved.Failed
            val called = file.filename?.takeIf { it.isNotBlank() } ?: name
            val rule = RenderTier.inspect(file.mediaType ?: "application/octet-stream", called, bytes).save
            val kept = RenderTier.bytesToSave(rule, bytes) ?: return@withContext PictureSaved.Failed
            write(called, RenderTier.typeToDeclare(bytes), kept)?.let { PictureSaved.To(it, rule is RenderTier.Save.PictureOnly) } ?: PictureSaved.Failed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PictureSaved.Failed
    }

    /** No answer is not a no: it is asked again by the next picture. */
    private suspend fun isServed(): Boolean = servedLock.withLock {
        _served.value ?: try {
            source.served().also { if (it) chatSize = source.hasChatSize(); _served.value = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /** Only bytes that are what the node says they are reach a decoder. */
    private suspend fun image(id: String, size: String, atMost: Int = Int.MAX_VALUE): ImageBitmap? {
        val copy = source.copy(room, id, size)
        if (copy.bytes.isEmpty() || copy.bytes.size > MAX_COPY_BYTES) return null
        return withContext(Dispatchers.Default) {
            val hex = Sha256.digest(copy.bytes).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
            if (!hex.equals(copy.sha256, ignoreCase = true)) null else orNone(TAG, "a picture's copy") { decode(copy.bytes).noLargerThan(atMost) }
        }
    }

    private companion object {
        const val NOBODY_HAS_IT = "files.bytes_not_held"
        const val TAG = "ChatPictures"
    }
}

/** The same picture with no edge longer than [edge]; itself where it is small enough. */
internal fun ImageBitmap.noLargerThan(edge: Int): ImageBitmap {
    val long = maxOf(width, height)
    if (long <= edge) return this
    val w = (width.toLong() * edge / long).toInt().coerceAtLeast(1)
    val h = (height.toLong() * edge / long).toInt().coerceAtLeast(1)
    return ImageBitmap(w, h).also { small ->
        androidx.compose.ui.graphics.Canvas(small).drawImageRect(
            this, dstSize = androidx.compose.ui.unit.IntSize(w, h),
            paint = androidx.compose.ui.graphics.Paint().apply { filterQuality = androidx.compose.ui.graphics.FilterQuality.High },
        )
    }
}

/** The pictures of [room], from the person's own node. */
@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
fun chatPicturesOf(room: String, client: ai.ciris.mobile.shared.api.CIRISApiClient, nodeUrl: String): ChatPictures =
    ChatPictures(room, client.pictureSource(nodeUrl), decode = { it.decodeToImageBitmap() })
