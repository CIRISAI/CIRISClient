package ai.ciris.mobile.shared.viewmodels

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
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.decodeToImageBitmap

/** `size=info` of a picture's safe copy: enough to keep its room before it is there. */
@Serializable
data class PictureInfo(val width: Int, val height: Int)

/** The safe copy's bytes, and the digest the node sent with them. */
class PictureBytes(val bytes: ByteArray, val sha256: String?)

/**
 * The safe copies of pictures, made by the person's own node (CSD-091 §2.5, CIRISServer#1004). The client never decodes
 * the file as it was sent (CC 5.3.2.12), so there is no way here to ask for it.
 */
interface PictureSource {
    /** `renditions` of the node's media policy: nothing is asked for where it isn't true. */
    suspend fun served(): Boolean
    suspend fun info(room: String, id: String): PictureInfo
    suspend fun copy(room: String, id: String, size: String): PictureBytes
}

/** Where a picture stands. Anything but these two draws the file's row. */
sealed interface PictureStand {
    val ratio: Float

    /** Its size is known and it is on its way. */
    data class Coming(override val ratio: Float) : PictureStand
    data class Here(override val ratio: Float, val image: ImageBitmap) : PictureStand
}

const val PICTURE_THUMB = "thumb"
const val PICTURE_WHOLE = "display"

/** What the node may send as a safe copy: 2048 px on the long edge fit well inside it. */
private const val MAX_COPY_BYTES = 16 * 1024 * 1024

/** The pictures of the chat that is open. One [ChatPictures] for each room; it keeps no more than [keep] of them. */
class ChatPictures(
    private val room: String,
    private val source: PictureSource,
    private val decode: (ByteArray) -> ImageBitmap,
    private val keep: Int = 60,
) {
    private val _stands = MutableStateFlow<Map<String, PictureStand>>(emptyMap())
    val stands: StateFlow<Map<String, PictureStand>> = _stands.asStateFlow()

    private var served: Boolean? = null
    private val servedLock = Mutex()
    private val asked = mutableSetOf<String>()
    private val askedLock = Mutex()

    /** Two at a time: the node makes a copy when it is first asked for, and has two hands for it. */
    private val hands = Semaphore(2)

    /** Bring the picture [id], once. What doesn't come leaves the file's row, and says nothing: the file is there all the same. */
    suspend fun bring(id: String, mime: String?) {
        if (mime?.startsWith("image/") != true || !isServed()) return
        if (!askedLock.withLock { asked.add(id) }) return
        try {
            hands.withPermit {
                val info = source.info(room, id)
                if (info.width <= 0 || info.height <= 0) return
                val ratio = info.width.toFloat() / info.height
                _stands.update { it + (id to PictureStand.Coming(ratio)) }
                val image = image(id, PICTURE_THUMB)
                _stands.update { all ->
                    val next = if (image == null) all - id else all + (id to PictureStand.Here(ratio, image))
                    next.entries.toList().takeLast(keep).associate { it.key to it.value }
                }
            }
        } catch (e: CancellationException) {
            // The page was left: the next one asks again.
            askedLock.withLock { asked.remove(id) }
            _stands.update { all -> if (all[id] is PictureStand.Coming) all - id else all }
            throw e
        } catch (e: Exception) {
            _stands.update { it - id }
        }
    }

    /** The whole picture, for a press on it; null where it didn't come. */
    suspend fun whole(id: String): ImageBitmap? = try {
        if (isServed()) image(id, PICTURE_WHOLE) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun isServed(): Boolean = servedLock.withLock {
        served ?: (try { source.served() } catch (e: CancellationException) { throw e } catch (e: Exception) { false }).also { served = it }
    }

    /** Only bytes that are what the node says they are reach a decoder. */
    private suspend fun image(id: String, size: String): ImageBitmap? {
        val copy = source.copy(room, id, size)
        if (copy.bytes.isEmpty() || copy.bytes.size > MAX_COPY_BYTES) return null
        return withContext(Dispatchers.Default) {
            val hex = Sha256.digest(copy.bytes).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
            if (!hex.equals(copy.sha256, ignoreCase = true)) null else decode(copy.bytes)
        }
    }
}

/** The pictures of [room], from the person's own node. */
@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
fun chatPicturesOf(room: String, client: ai.ciris.mobile.shared.api.CIRISApiClient, nodeUrl: String): ChatPictures =
    ChatPictures(room, client.pictureSource(nodeUrl), decode = { it.decodeToImageBitmap() })
