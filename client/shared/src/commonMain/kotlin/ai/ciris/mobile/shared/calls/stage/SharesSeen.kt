package ai.ciris.mobile.shared.calls.stage

/**
 * Which shared screens have a place on the stage (CSD-134 §2.8): one that brings no picture for [WAITS_MS] gives it back, and has it
 * again with its next picture. A device on a slow line shares and sends nothing of it, and an empty area hid the people who
 * were seen.
 */
class SharesSeen {
    /** Since when each has brought nothing. */
    private val since = mutableMapOf<String, Long>()
    private val away = mutableSetOf<String>()

    /**
     * [pictured]: there is a picture of it now. It stands for [lingersMs] after the last one came, which counts. [drawn]: the
     * stage draws its place. Where it does not, nothing is decoded, and that there is no picture says nothing.
     */
    fun has(stream: String, pictured: Boolean, drawn: Boolean, nowMs: Long, lingersMs: Long): Boolean {
        if (pictured) {
            since[stream] = nowMs - lingersMs
            away -= stream
        } else if (stream !in away) {
            if (!drawn) since[stream] = nowMs
            else if (nowMs - since.getOrPut(stream) { nowMs } >= WAITS_MS) away += stream
        }
        return stream !in away
    }

    /** These have no place and are decoded all the same: else their next picture would never be seen. */
    fun waiting(): Set<String> = away.toSet()

    /** Only these are shared now. */
    fun keep(streams: Set<String>) { since.keys.retainAll(streams); away.retainAll(streams) }

    companion object { const val WAITS_MS = 5_000L }
}
