package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.models.notifications.IncomingEvent
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The stream of what comes in, on one device. It returns when the stream ends and throws when it cannot be opened. */
interface IncomingTransport {
    suspend fun stream(onEvent: suspend (IncomingEvent) -> Unit)
}

/**
 * **Hears what comes in for as long as somebody is signed in** (CSD-155): `GET /v1/self/notifications/events` on a
 * device that names `self:notifications`. Each event goes to [alerts] and to whoever keeps the list it is about
 * ([onMessage], [onAsked]); a stream that fell behind, or was opened again, says only that the lists are to be read
 * ([onResync]): what came while nobody listened is not told later.
 *
 * A stream that drops is opened again, each wait twice the last up to [MAX_WAIT_MS]. A phone's app that iOS stopped
 * hears nothing: waking it is a push.
 */
class IncomingWatcher(
    private val transport: IncomingTransport,
    private val scope: CoroutineScope,
    private val alerts: IncomingAlerts,
    private val onMessage: (room: String) -> Unit = {},
    private val onAsked: () -> Unit = {},
    private val onResync: () -> Unit = {},
    private val wait: suspend (ms: Long) -> Unit = { delay(it) },
) {
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var pause = MIN_WAIT_MS
            var opened = false
            while (isActive) {
                // Opened again: whatever came meanwhile is in the lists, and is not told.
                if (opened) runCatching { onResync() }
                opened = true
                try {
                    transport.stream { event ->
                        pause = MIN_WAIT_MS
                        apply(event)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PlatformLogger.i(TAG, "incoming stream dropped: ${errorForLog(e)}")
                }
                wait(pause)
                pause = (pause * 2).coerceAtMost(MAX_WAIT_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    internal fun apply(event: IncomingEvent) {
        when (event) {
            is IncomingEvent.Message -> runCatching { onMessage(event.room) }
            is IncomingEvent.Request, is IncomingEvent.Invitation -> runCatching { onAsked() }
            IncomingEvent.Resync -> runCatching { onResync() }
        }
        alerts.on(event)
    }

    companion object {
        const val MIN_WAIT_MS = 2_000L
        const val MAX_WAIT_MS = 60_000L
        private const val TAG = "IncomingWatcher"
    }
}
