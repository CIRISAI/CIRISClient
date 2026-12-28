package ai.ciris.mobile.shared.calls.media

/**
 * What the call's sound really does BEHIND the counting of what arrives (CSD-134 §2.2). On 2026-12-26 an iPhone got every piece
 * of the other's sound and played none, and its microphone gave nothing, while everything counted before the loudspeaker said
 * "whole". So this is asked of the engine itself. Numbers and the kind of route: no sound, no name, nobody's id.
 */
data class SoundFacts(
    val running: Boolean,
    /** People's players, and how many of them play. */
    val players: Int,
    val playing: Int,
    /** Pieces the loudspeaker has finished playing, all people together. */
    val played: Long,
    /** Buffers the microphone has given. */
    val heard: Long,
    val restarts: Int,
    val inputHz: Int,
    val inputChannels: Int,
    /** Kinds of device, as the system names them: "Speaker", "MicrophoneBuiltIn". */
    val route: String,
    val volume: Float,
    /** The loudest of the mix since the last look, 0 to 1; null outside test mode. */
    val level: Float? = null,
) {
    fun line(): String = "running=$running players=$playing/$players played=$played heard=$heard restarts=$restarts input=${inputHz}Hz/${inputChannels}ch route=$route volume=${(volume * 100).toInt()}%" +
        (level?.let { " level=${(it * 1000).toInt()}/1000" } ?: "")
}

/** A microphone that is there and gives nothing: two looks in a row, a second apart, without one new piece. */
class SilentMicrophone {
    private var last = -1L
    private var still = 0

    /** [pieces] so far; true while it gives nothing. */
    fun look(pieces: Long): Boolean {
        still = if (pieces == last) still + 1 else 0
        last = pieces
        return still >= LOOKS
    }

    companion object {
        const val EVERY_MS = 1_000L
        const val LOOKS = 2
    }
}

/**
 * When a sound's engine that the system stopped may be started again: the first time at once, then after [WAITS], each counted
 * from the start before it. It slows down and NEVER GIVES UP: a call that gives up is a silent one. After [QUIET_MS] without a
 * start it is quick again.
 */
class RestartPace {
    private var starts = 0
    private var last = 0L

    /** How long to wait from [nowMs] on; 0 means now, and counts as a start. */
    fun waitMs(nowMs: Long): Long {
        if (starts > 0 && nowMs - last >= QUIET_MS) starts = 0
        val wait = if (starts == 0) 0 else (last + WAITS[minOf(starts, WAITS.size) - 1] - nowMs).coerceAtLeast(0)
        if (wait == 0L) { starts++; last = nowMs }
        return wait
    }

    companion object {
        val WAITS = listOf(300L, 1_000L, 2_000L, 5_000L)
        const val QUIET_MS = 20_000L
    }
}
