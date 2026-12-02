package ai.ciris.mobile.shared.calls

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What this device measured of its own call, for `POST /v1/chat/{room}/call/stats`
 * (CIRISServer 0.6). Edge cannot see these; the node only writes them to its log,
 * so the next field call is fully captured. Every field is optional, and a field
 * this device does not know is left out, never sent as 0.
 */
data class CallStats(
    /** The size of the picture this device last decoded from someone else. */
    val width: Int? = null,
    val height: Int? = null,
    /** The size this device's camera sends, only while it sends. */
    val sentWidth: Int? = null,
    val sentHeight: Int? = null,
    /** Pictures decoded from others, per second, over the last window. */
    val decodedFps: Float? = null,
    /** What this device's camera sent, in bits per second, over the last window. */
    val encoderBps: Long? = null,
    /** The camera's codec while it sends (`av1`, `h264`, `vp8`, `vp9`), else `opus` while audio runs. */
    val codec: String? = null,
    val cameraOn: Boolean? = null,
    val micOn: Boolean? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        width?.let { put("width", it) }
        height?.let { put("height", it) }
        sentWidth?.let { put("sent_width", it) }
        sentHeight?.let { put("sent_height", it) }
        decodedFps?.let { put("decoded_fps", it) }
        encoderBps?.let { put("encoder_bps", it) }
        codec?.let { put("codec", it) }
        cameraOn?.let { put("camera_on", it) }
        micOn?.let { put("mic_on", it) }
    }
}

/** How a stats post went. Only [NOT_SERVED] stops the posting for the rest of the call. */
enum class StatsAnswer {
    /** 204. */
    SENT,
    /** 409 `call.not_joined`: the node no longer holds this device in the call. */
    NOT_JOINED,
    /** The node has no such route (404/405): a node before 0.6, or one without the change. */
    NOT_SERVED,
    /** No answer, or one that says nothing about the route. Tried again at the next tick. */
    FAILED;

    companion object {
        fun of(status: Int): StatsAnswer = when (status) {
            204, 200 -> SENT
            409 -> NOT_JOINED
            404, 405 -> NOT_SERVED
            else -> FAILED
        }
    }
}

/**
 * Counts over one window and turns them into [CallStats]. The view model feeds it
 * each decoded picture and each byte its camera sends, and takes a reading every
 * [CallStatsWindow.PERIOD_MS]. Thread-safe enough for counters read once a window:
 * a frame counted into the next window instead of this one moves nothing that matters.
 */
class CallStatsWindow(private val now: () -> Long) {
    private var started = now()
    private var decoded = 0
    private var sentBytes = 0L
    @kotlin.concurrent.Volatile var lastWidth: Int? = null
        private set
    @kotlin.concurrent.Volatile var lastHeight: Int? = null
        private set

    fun decodedFrame(width: Int, height: Int) {
        decoded++
        lastWidth = width
        lastHeight = height
    }

    @kotlin.concurrent.Volatile private var sentWidth: Int? = null
    @kotlin.concurrent.Volatile private var sentHeight: Int? = null

    /** A picture the camera captured to send, at its real size. */
    fun captured(width: Int, height: Int) {
        sentWidth = width
        sentHeight = height
    }

    fun sent(bytes: Int) {
        sentBytes += bytes
    }

    /** The reading since the last one, and a new window. */
    fun take(codec: String?, cameraOn: Boolean, micOn: Boolean, sending: Boolean): CallStats {
        val t = now()
        val ms = (t - started).coerceAtLeast(1)
        val stats = CallStats(
            width = lastWidth,
            height = lastHeight,
            sentWidth = if (sending) sentWidth else null,
            sentHeight = if (sending) sentHeight else null,
            decodedFps = if (lastWidth == null) null else decoded * 1000f / ms,
            encoderBps = if (sending) sentBytes * 8_000 / ms else null,
            codec = codec,
            cameraOn = cameraOn,
            micOn = micOn,
        )
        started = t
        decoded = 0
        sentBytes = 0
        return stats
    }

    companion object {
        const val PERIOD_MS = 5_000L
    }
}
