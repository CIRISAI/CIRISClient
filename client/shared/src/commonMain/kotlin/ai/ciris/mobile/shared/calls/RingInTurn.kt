package ai.ciris.mobile.shared.calls

import kotlin.concurrent.Volatile

/**
 * The ring and a call share one audio session (iOS) and take it in turns: a ring that is asked for while a call still has the
 * sound waits, and sounds once the call has let go, if it is still wanted by then. A call lets its loudspeaker go a moment after
 * the person hung up, and the ring of a second room is asked for in that moment.
 *
 * [start] and [stop] come from any thread. Everything the ring does is given to [inTurn], which runs one piece at a time.
 */
internal class RingInTurn(
    private val inTurn: (() -> Unit) -> Unit,
    /** Whether a call has the sound now. Asked in turn. */
    private val callHasIt: () -> Boolean,
    private val open: () -> Unit,
    private val close: () -> Unit,
    private val onWait: () -> Unit = {},
) {
    /** Something rings here and should be heard. */
    @Volatile var wanted = false
        private set

    fun start() {
        wanted = true
        inTurn { openNow() }
    }

    fun stop() {
        wanted = false
        inTurn { if (!wanted) close() }
    }

    /** The call has let the sound go, all of it. */
    fun callIsOver() = inTurn { openNow() }

    private fun openNow() {
        if (!wanted) return
        if (callHasIt()) onWait() else open()
    }
}
