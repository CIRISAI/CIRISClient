package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Asks for a keyframe of this device's own video, at most once per [everyMs] (CSD-134 §2.6).
 * The first want is asked at once: the person whose link just came up sees a picture now,
 * not at the next periodic keyframe. Any number of wants inside the following [everyMs]
 * become ONE more ask when it is over, so a link that came up just after the first keyframe
 * left is not left without one, and a burst of links costs two keyframes, never one each.
 * A keyframe is many times the size of an ordinary frame; sent per link on a call that is
 * reconnecting, it is what would make the reconnecting worse.
 */
class KeyframeAsks(
    scope: CoroutineScope,
    private val everyMs: Long = EVERY_MS,
    private val ask: () -> Unit,
) {
    private val wants = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            for (want in wants) {
                ask()
                delay(everyMs)
            }
        }
    }

    /** A keyframe is wanted. Never blocks, and never asks more often than the limit. */
    fun want() {
        wants.trySend(Unit)
    }

    companion object {
        const val EVERY_MS = 1_000L
    }
}
